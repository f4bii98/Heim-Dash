"""Contract checks runnable without a live Home Assistant or YouTube account."""
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("tablet_protocol", Path(__file__).resolve().parents[1] / "custom_components/homedash_player/protocol.py")
protocol = importlib.util.module_from_spec(spec)
spec.loader.exec_module(protocol)


class TabletProtocolTests(unittest.TestCase):
    def test_signed_stream_url_is_preserved(self):
        url = "https://audio.example.test/play?signature=example%2Btoken&expire=123"
        self.assertEqual(protocol.validate_url(url), url)

    def test_only_network_audio_is_accepted(self):
        for url in ("file:///etc/passwd", "content://media/audio/1", "javascript:alert(1)", "https://name:password@example.test/song", "http:///missing-host"):
            with self.subTest(url=url), self.assertRaises(ValueError):
                protocol.validate_url(url)

    def test_stream_secrets_never_enter_state(self):
        state = protocol.playback_state({"state": "playing", "url": "https://example.test/private", "access_token": "secret", "title": "song"})
        self.assertNotIn("url", state)
        self.assertNotIn("access_token", state)
        self.assertEqual(state["title"], "song")

    def test_bad_time_or_volume_is_rejected(self):
        for payload in ({"position": -1}, {"duration": float("nan")}, {"position": float("inf")}, {"volume": 1.1}, {"volume": -0.1}, {"volume": float("nan")}):
            with self.subTest(payload=payload), self.assertRaises(ValueError):
                protocol.playback_state(payload)

    def test_only_valid_player_states_are_reported(self):
        for state in ("playing", "paused", "idle", "buffering"):
            self.assertEqual(protocol.playback_state({"state": state})["state"], state)
        with self.assertRaises(ValueError):
            protocol.playback_state({"state": "unknown_custom_state"})

    def test_track_end_can_be_distinguished_from_stop(self):
        ended = protocol.playback_state({"state": "idle", "position": 6, "duration": 6})
        stopped = protocol.playback_state({"state": "idle", "position": 0, "duration": 0})
        self.assertEqual(ended["position"], ended["duration"])
        self.assertNotEqual(ended, stopped)


if __name__ == "__main__":
    unittest.main()
