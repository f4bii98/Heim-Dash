"""Small, provider-independent tablet protocol. No YouTube implementation is bundled."""
from urllib.parse import urlsplit


def validate_url(url: str) -> str:
    parsed = urlsplit(url)
    if parsed.scheme not in ("http", "https") or not parsed.hostname or parsed.username or parsed.password:
        raise ValueError("Only HTTP(S) audio URLs without embedded credentials are supported")
    return url


def playback_state(payload: dict) -> dict:
    """Allow only player data; never persist URLs or authentication material."""
    state = payload.get("state", "idle")
    if state not in {"idle", "playing", "paused", "buffering"}:
        raise ValueError("Invalid playback state")
    result = {"state": state}
    for key in ("position", "duration"):
        value = float(payload.get(key, 0))
        if not 0 <= value < 1e9:
            raise ValueError("Invalid playback time")
        result[key] = value
    volume = float(payload.get("volume", 1))
    if not 0 <= volume <= 1:
        raise ValueError("Invalid volume")
    result["volume"] = volume
    result["title"] = str(payload.get("title", ""))[:500]
    result["error"] = bool(payload.get("error", False))
    return result
