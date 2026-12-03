"""Exercise bridge ownership and cleanup with a minimal HA API harness."""
import importlib.util
from pathlib import Path
import sys
import types
import unittest
from unittest.mock import Mock, patch

ROOT = Path(__file__).resolve().parents[1] / "custom_components/heimdash_player"


class Error(Exception):
    pass


def module(name, **attrs):
    value = types.ModuleType(name)
    value.__dict__.update(attrs)
    return value


# Only the HA plumbing is stubbed; the callbacks, ownership checks and protocol are production code.
ws_api = module("homeassistant.components.websocket_api", websocket_command=lambda schema: lambda fn: fn, async_register_command=Mock())
registry = Mock()
dispatch = Mock()
modules = {
    "probatio": module("probatio", Required=lambda x: x, Optional=lambda x: x, Coerce=lambda x: x),
    "homeassistant": module("homeassistant"),
    "homeassistant.auth": module("homeassistant.auth"),
    "homeassistant.auth.permissions": module("homeassistant.auth.permissions"),
    "homeassistant.auth.permissions.const": module("homeassistant.auth.permissions.const", POLICY_CONTROL="control"),
    "homeassistant.components": module("homeassistant.components", websocket_api=ws_api),
    "homeassistant.config_entries": module("homeassistant.config_entries", ConfigEntry=object),
    "homeassistant.const": module("homeassistant.const", Platform=types.SimpleNamespace(MEDIA_PLAYER="media_player")),
    "homeassistant.core": module("homeassistant.core", HomeAssistant=object, callback=lambda fn: fn),
    "homeassistant.exceptions": module("homeassistant.exceptions", HomeAssistantError=Error, Unauthorized=PermissionError),
    "homeassistant.helpers": module("homeassistant.helpers", entity_registry=types.SimpleNamespace(async_get=lambda hass: registry)),
    "homeassistant.helpers.dispatcher": module("homeassistant.helpers.dispatcher", async_dispatcher_send=dispatch),
    "homeassistant.util": module("homeassistant.util", dt=types.SimpleNamespace(utcnow=lambda: "now")),
}
spec = importlib.util.spec_from_file_location("bridge_under_test", ROOT / "__init__.py", submodule_search_locations=[str(ROOT)])
bridge = importlib.util.module_from_spec(spec)
with patch.dict(sys.modules, {**modules, "bridge_under_test": bridge}):
    spec.loader.exec_module(bridge)


class BridgeTests(unittest.TestCase):
    def setUp(self):
        self.tablet = bridge.Tablet("tablet-id", "Test Tablet")
        self.hass = types.SimpleNamespace(data={"heimdash_player": {"entry": self.tablet}})
        self.connection = Mock()
        self.connection.subscriptions = {}
        self.connection.user.permissions.check_entity.return_value = True
        registry.async_get_entity_id.return_value = "media_player.test_tablet"

    def subscribe(self, id=1):
        bridge.subscribe(self.hass, self.connection, {"id": id, "tablet_id": "tablet-id"})

    def test_unpaired_tablet_cannot_subscribe(self):
        with self.assertRaises(Error):
            bridge.subscribe(self.hass, self.connection, {"id": 1, "tablet_id": "other"})

    def test_permission_is_checked_on_exact_entity(self):
        self.connection.user.permissions.check_entity.return_value = False
        with self.assertRaises(PermissionError):
            self.subscribe()
        self.connection.user.permissions.check_entity.assert_called_with("media_player.test_tablet", "control")
        self.assertIsNone(self.tablet.connection)

    def test_newest_connection_wins_after_reconnect(self):
        self.subscribe()
        old_cleanup = self.connection.subscriptions[1]
        other = Mock(subscriptions={})
        other.user.permissions.check_entity.return_value = True
        bridge.subscribe(self.hass, other, {"id": 2, "tablet_id": "tablet-id"})
        other.send_error.assert_not_called()
        self.assertIs(self.tablet.connection, other)
        self.assertNotIn(1, self.connection.subscriptions)
        old_cleanup()  # the dead socket closing later must not disconnect the new session
        self.assertIs(self.tablet.connection, other)
        with self.assertRaises(PermissionError):
            bridge.report_state(self.hass, self.connection, {"id": 3, "tablet_id": "tablet-id", "state": "idle"})

    def test_state_reports_must_come_from_connected_tablet(self):
        self.subscribe()
        with self.assertRaises(PermissionError):
            bridge.report_state(self.hass, Mock(), {"id": 2, "tablet_id": "tablet-id", "state": "playing"})

    def test_reports_update_state_and_completion_position(self):
        self.subscribe()
        bridge.report_state(self.hass, self.connection, {"id": 2, "tablet_id": "tablet-id", "state": "idle", "position": 6, "duration": 6})
        self.assertEqual(self.tablet.state["position"], 6)
        self.assertEqual(self.tablet.updated_at, "now")
        self.connection.send_result.assert_called_with(2)

    def test_disconnect_marks_unavailable_and_rejects_commands(self):
        self.subscribe()
        self.connection.subscriptions[1]()
        self.assertIsNone(self.tablet.connection)
        with self.assertRaises(Error):
            self.tablet.command("play")

    def test_old_unsubscribe_does_not_disconnect_new_session(self):
        self.subscribe()
        old_cleanup = self.connection.subscriptions[1]
        old_cleanup()
        self.subscribe(2)
        old_cleanup()
        self.assertIs(self.tablet.connection, self.connection)
        self.assertEqual(self.tablet.subscription_id, 2)

    def test_valid_audio_command_uses_only_current_subscription(self):
        self.subscribe()
        self.tablet.command("play_media", url="https://example.test/test.mp3", title="Test")
        self.connection.send_event.assert_called_with(1, {"action": "play_media", "url": "https://example.test/test.mp3", "title": "Test"})
        with self.assertRaises(Error):
            self.tablet.command("play_media", url="file:///private/file")

    def test_steady_playback_keeps_updated_at(self):
        from datetime import datetime, timedelta
        start = datetime(2026, 1, 1)
        clock = [start]
        with patch.object(bridge, "dt_util", types.SimpleNamespace(utcnow=lambda: clock[0])):
            self.subscribe()
            report = lambda id, **kw: bridge.report_state(self.hass, self.connection, {"id": id, "tablet_id": "tablet-id", "duration": 200, **kw})
            report(2, state="playing", position=10)
            self.assertEqual(self.tablet.updated_at, start)
            dispatch.reset_mock()
            clock[0] = start + timedelta(seconds=5)
            report(3, state="playing", position=15.3)
            self.assertEqual(self.tablet.updated_at, start)
            self.assertEqual(self.tablet.state["position"], 10)
            dispatch.assert_not_called()
            self.connection.send_result.assert_called_with(3)
            report(4, state="playing", position=60)  # seek
            self.assertEqual(self.tablet.updated_at, clock[0])
            clock[0] += timedelta(seconds=5)
            report(5, state="paused", position=65)
            self.assertEqual(self.tablet.state["state"], "paused")
            updated = self.tablet.updated_at
            clock[0] += timedelta(seconds=30)
            report(6, state="paused", position=65)  # idle repeats change nothing
            self.assertEqual(self.tablet.updated_at, updated)


if __name__ == "__main__":
    unittest.main()
