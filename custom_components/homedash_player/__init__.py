"""Authenticated Home Assistant WebSocket bridge to a Home-Dash tablet."""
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

DOMAIN = "homedash_player"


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
            raise HomeAssistantError("Home-Dash tablet is not connected")
        if action == "play_media":
            validate_url(data["url"])
        self.connection.send_event(self.subscription_id, {"action": action, **data})


async def async_setup(hass: HomeAssistant, config: dict) -> bool:
    hass.data.setdefault(DOMAIN, {})
    websocket_api.async_register_command(hass, subscribe)
    websocket_api.async_register_command(hass, report_state)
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
    raise HomeAssistantError("Tablet is not configured. Add the Home-Dash Tablet Player integration first.")


@websocket_api.websocket_command({vol.Required("type"): f"{DOMAIN}/subscribe", vol.Required("tablet_id"): str})
@callback
def subscribe(hass, connection, msg):
    tablet = authorized_tablet(hass, connection, msg["tablet_id"])
    if tablet.connection is not None:
        connection.send_error(msg["id"], "already_connected", "This tablet already has an active connection")
        return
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
    tablet.state = playback_state(msg)
    tablet.updated_at = dt_util.utcnow()
    tablet.publish(hass)
    connection.send_result(msg["id"])
