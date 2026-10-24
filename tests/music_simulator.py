"""Local HA-compatible fixture: real tablet audio + search/browse/queue feedback.
Run: python -m pip install websockets; python tests/music_simulator.py /path/test.mp3
The fixture listens only on loopback. No Google requests or credentials.
"""
import asyncio
import json
from pathlib import Path
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import websockets

AUDIO = Path(sys.argv[1]).read_bytes()
ENTITY = "media_player.test_youtube"
WS_PORT, HTTP_PORT = 18765, 18766


class Audio(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path != "/test.mp3":
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header("Content-Type", "audio/mpeg")
        self.send_header("Content-Length", str(len(AUDIO)))
        self.end_headers()
        self.wfile.write(AUDIO)

    def log_message(self, *args):
        pass


def node(id, type, title, play=False, expand=False, children=None):
    return dict(media_content_id=id, media_content_type=type, title=title, can_play=play, can_expand=expand, children=children or [])


async def session(ws, *args):
    await ws.send(json.dumps({"type": "auth_required", "ha_version": "2026.10.2"}))
    auth = json.loads(await ws.recv())
    if auth.get("access_token") != "local-test":
        await ws.send(json.dumps({"type": "auth_invalid"}))
        return
    await ws.send(json.dumps({"type": "auth_ok"}))
    receiver = None
    advanced = False
    started = False
    query = ""

    async def send(data):
        await ws.send(json.dumps(data))

    async def command(action, **data):
        if receiver is not None:
            await send({"type": "event", "id": receiver, "event": {"action": action, **data}})

    try:
        async for raw in ws:
            msg = json.loads(raw)
            kind = msg["type"]
            result = None
            error = False
            if kind == "get_config":
                result = {"location_name": "Music Test"}
            elif kind == "config/entity_registry/list":
                result = [{"entity_id": ENTITY, "platform": "ytube_music_player"}]
            elif kind.startswith("config/"):
                result = []
            elif kind == "get_states":
                result = [{"entity_id": ENTITY, "state": "idle", "attributes": {"friendly_name": "Test YouTube", "supported_features": 65535, "source_list": ["Test Tablet"]}}]
            elif kind == "homedash_player/subscribe":
                receiver = msg["id"]
                result = {"tablet_id": msg["tablet_id"]}
            elif kind == "homedash_player/state":
                # A provider would advance its playlist after the receiver reports track completion.
                if started and not advanced and msg["state"] == "idle" and msg.get("position", 0) > 1:
                    advanced = True
                    await command("play_media", url=f"http://127.0.0.1:{HTTP_PORT}/test.mp3", title="Testmusik 2")
            elif kind == "media_player/browse_media":
                if msg.get("media_content_type") == "search":
                    result = node("", "search", query, children=[node("test-track", "track", "Testmusik", play=True)])
                elif msg.get("media_content_id") == "album":
                    result = node("album", "album", "Testalbum", children=[node("test-track", "track", "Testmusik", play=True)])
                else:
                    result = node("library", "library", "Bibliothek", children=[node("album", "album", "Testalbum", expand=True)])
            elif kind == "call_service":
                action = msg["service"]
                data = msg.get("service_data", {})
                if action == "search":
                    query = data["query"]
                    error = query == "fail"
                elif action == "play_media":
                    started = True
                    await command("play_media", url=f"http://127.0.0.1:{HTTP_PORT}/test.mp3", title="Testmusik")
                elif action in {"media_play", "media_pause", "media_stop"}:
                    await command(action.removeprefix("media_"))
                elif action == "media_seek":
                    await command("seek", position=data["seek_position"])
                elif action == "volume_set":
                    await command("volume", volume=data["volume_level"])
            if error:
                await send({"type": "result", "id": msg["id"], "success": False, "error": {"code": "test_failure", "message": "Expected fixture failure"}})
            else:
                await send({"type": "result", "id": msg["id"], "success": True, "result": result})
    except websockets.exceptions.ConnectionClosed:
        pass


async def main():
    threading.Thread(target=ThreadingHTTPServer(("127.0.0.1", HTTP_PORT), Audio).serve_forever, daemon=True).start()
    async with websockets.serve(session, "127.0.0.1", WS_PORT):
        print("Music simulator ready", flush=True)
        await asyncio.Future()


if __name__ == "__main__":
    asyncio.run(main())
