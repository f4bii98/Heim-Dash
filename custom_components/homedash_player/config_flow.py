"""Pair a tablet by the installation ID displayed in Home-Dash."""
import re
try:
    import probatio as vol
except ImportError:
    import voluptuous as vol
from homeassistant import config_entries

from . import DOMAIN


class ConfigFlow(config_entries.ConfigFlow, domain=DOMAIN):
    VERSION = 1

    async def async_step_user(self, user_input=None):
        errors = {}
        if user_input is not None:
            tablet_id = user_input["tablet_id"].strip()
            if not re.fullmatch(r"[a-zA-Z0-9_-]{8,80}", tablet_id):
                errors["tablet_id"] = "invalid_id"
            else:
                await self.async_set_unique_id(tablet_id)
                self._abort_if_unique_id_configured()
                return self.async_create_entry(title=user_input["name"].strip() or "Home-Dash Tablet", data={"tablet_id": tablet_id})
        return self.async_show_form(step_id="user", data_schema=vol.Schema({vol.Required("name", default="Home-Dash Tablet"): str, vol.Required("tablet_id"): str}), errors=errors)
