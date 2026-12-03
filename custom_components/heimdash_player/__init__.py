"""Authenticated Home Assistant WebSocket bridge to a HeimDash tablet."""
from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

try:
    import probatio as vol
except ImportError:  # Home Assistant versions before the schema-library rename.
    import voluptuous as vol

from homeassistant.auth.permissions.const import POLICY_CONTROL
from homeassistant.components import websocket_api
from homeassistant.config_entries import ConfigEntry
from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, callback
from homeassistant.exceptions import HomeAssistantError, Unauthorized
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers.dispatcher import async_dispatcher_send
from homeassistant.util import dt as dt_util

from .protocol import playback_state, validate_url

DOMAIN = "heimdash_player"


@dataclass
class Tablet:
    tablet_id: str
    name: str
    connection: Any = None
    subscription_id: int | None = None
    state: dict = field(default_factory=lambda: playback_state({}))
    updated_at: Any = None

    @callback
    def publish(self, hass):
        async_dispatcher_send(hass, f"{DOMAIN}_{self.tablet_id}")

    @callback
    def command(self, action, **data):
        if self.connection is None:
            raise HomeAssistantError("HeimDash tablet is not connected")
        if action == "play_media":
            try:
                validate_url(data["url"])
            except ValueError as err:
                raise HomeAssistantError(str(err)) from err
        self.connection.send_event(self.subscription_id, {"action": action, **data})


async def async_setup(hass: HomeAssistant, config: dict) -> bool:
    hass.data.setdefault(DOMAIN, {})
    websocket_api.async_register_command(hass, subscribe)
    websocket_api.async_register_command(hass, report_state)
    websocket_api.async_register_command(hass, subscribe_live)
    return True


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry) -> bool:
    hass.data.setdefault(DOMAIN, {})[entry.entry_id] = Tablet(entry.data["tablet_id"], entry.title)
    await hass.config_entries.async_forward_entry_setups(entry, [Platform.MEDIA_PLAYER])
    return True


async def async_unload_entry(hass: HomeAssistant, entry: ConfigEntry) -> bool:
    if await hass.config_entries.async_unload_platforms(entry, [Platform.MEDIA_PLAYER]):
        tablet = hass.data[DOMAIN].pop(entry.entry_id)
        if tablet.connection is not None:
            tablet.connection.subscriptions.pop(tablet.subscription_id, lambda: None)()
        return True
    return False


def authorized_tablet(hass, connection, tablet_id):
    for tablet in hass.data.get(DOMAIN, {}).values():
        if tablet.tablet_id != tablet_id:
            continue
        entity_id = er.async_get(hass).async_get_entity_id("media_player", DOMAIN, tablet_id)
        if not entity_id or not connection.user or not connection.user.permissions.check_entity(entity_id, POLICY_CONTROL):
            raise Unauthorized
        return tablet
    raise HomeAssistantError("Tablet is not configured. Add the HeimDash Tablet Player integration first.")


LIVE_ACTIVITY_EVENT = "heimdash_live_activity"


@websocket_api.websocket_command({vol.Required("type"): f"{DOMAIN}/subscribe_live"})
@callback
def subscribe_live(hass, connection, msg):
    """Forward HeimDash live-activity events to tablets whose HA user is not an administrator.

    Home Assistant only lets administrators subscribe to custom event types via subscribe_events. These events
    carry nothing but what automations deliberately send to the tablets, so any authenticated user may read them.
    Messages use the same shape as subscribe_events, so the app handles both alike. Only users allowed to control
    at least one configured HeimDash tablet may subscribe.
    """
    registry = er.async_get(hass)
    allowed = connection.user is not None and any(
        (entity_id := registry.async_get_entity_id("media_player", DOMAIN, tablet.tablet_id))
        and connection.user.permissions.check_entity(entity_id, POLICY_CONTROL)
        for tablet in hass.data.get(DOMAIN, {}).values()
    )
    if not allowed:
        raise Unauthorized

    @callback
    def forward(event):
        connection.send_message(websocket_api.event_message(
            msg["id"],
            {"event_type": event.event_type, "data": event.data, "time_fired": event.time_fired.isoformat()},
        ))

    connection.subscriptions[msg["id"]] = hass.bus.async_listen(LIVE_ACTIVITY_EVENT, forward)
    connection.send_result(msg["id"])


@websocket_api.websocket_command({vol.Required("type"): f"{DOMAIN}/subscribe", vol.Required("tablet_id"): str})
@callback
def subscribe(hass, connection, msg):
    tablet = authorized_tablet(hass, connection, msg["tablet_id"])
    if tablet.connection is not None:
        # The newest connection wins: after a Wi-Fi drop HA may still hold the dead socket for a while, and
        # refusing the reconnect would leave the player unusable until HA notices the old one is gone.
        old_connection, old_id = tablet.connection, tablet.subscription_id
        tablet.connection = None
        tablet.subscription_id = None
        old_connection.subscriptions.pop(old_id, None)
    tablet.connection = connection
    tablet.subscription_id = msg["id"]
    tablet.state = playback_state({})
    tablet.updated_at = dt_util.utcnow()

    @callback
    def disconnect():
        if tablet.connection is connection and tablet.subscription_id == msg["id"]:
            tablet.connection = None
            tablet.subscription_id = None
            tablet.publish(hass)

    connection.subscriptions[msg["id"]] = disconnect
    connection.send_result(msg["id"], {"tablet_id": tablet.tablet_id})
    tablet.publish(hass)


@websocket_api.websocket_command({
    vol.Required("type"): f"{DOMAIN}/state", vol.Required("tablet_id"): str,
    vol.Required("state"): str, vol.Optional("position"): vol.Coerce(float),
    vol.Optional("duration"): vol.Coerce(float), vol.Optional("volume"): vol.Coerce(float),
    vol.Optional("title"): str, vol.Optional("error"): bool,
})
@callback
def report_state(hass, connection, msg):
    tablet = authorized_tablet(hass, connection, msg["tablet_id"])
    if tablet.connection is not connection:
        raise Unauthorized
    try:
        new_state = playback_state(msg)
    except ValueError as err:
        connection.send_error(msg["id"], "invalid_format", str(err))
        return
    now = dt_util.utcnow()
    if not position_jumped(tablet.state, tablet.updated_at, new_state, now):
        # Same playback, position as extrapolated: keep updated_at so HA writes no new state row.
        connection.send_result(msg["id"])
        return
    tablet.state = new_state
    tablet.updated_at = now
    tablet.publish(hass)
    connection.send_result(msg["id"])


POSITION_TOLERANCE = 2.5


def position_jumped(old: dict, old_at, new: dict, now) -> bool:
    """True when anything but the steadily advancing position changed, or the position jumped."""
    if any(old[key] != new[key] for key in new if key != "position"):
        return True
    expected = old["position"]
    if old["state"] == "playing" and old_at is not None:
        expected += (now - old_at).total_seconds()
    return abs(new["position"] - expected) > POSITION_TOLERANCE
