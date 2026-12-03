"""A native URL audio sink controlled through Home Assistant's media_player API."""
from homeassistant.components import media_source
from homeassistant.components.media_player import (
    BrowseMedia, MediaPlayerEntity, MediaPlayerEntityFeature, MediaPlayerState, MediaType,
    async_process_play_media_url,
)
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.dispatcher import async_dispatcher_connect

from . import DOMAIN


async def async_setup_entry(hass, entry, async_add_entities):
    async_add_entities([TabletPlayer(hass.data[DOMAIN][entry.entry_id])])


class TabletPlayer(MediaPlayerEntity):
    _attr_should_poll = False
    _attr_supported_features = (
        MediaPlayerEntityFeature.PLAY_MEDIA | MediaPlayerEntityFeature.PLAY |
        MediaPlayerEntityFeature.PAUSE | MediaPlayerEntityFeature.STOP |
        MediaPlayerEntityFeature.SEEK | MediaPlayerEntityFeature.VOLUME_SET |
        MediaPlayerEntityFeature.TURN_ON | MediaPlayerEntityFeature.TURN_OFF |
        MediaPlayerEntityFeature.BROWSE_MEDIA | MediaPlayerEntityFeature.MEDIA_ANNOUNCE
    )

    def __init__(self, tablet):
        self.tablet = tablet
        self._attr_name = tablet.name
        self._attr_unique_id = tablet.tablet_id
        self._attr_device_info = {"identifiers": {(DOMAIN, tablet.tablet_id)}, "name": tablet.name, "manufacturer": "HeimDash", "model": "Android Tablet Player"}

    async def async_added_to_hass(self):
        self.async_on_remove(async_dispatcher_connect(self.hass, f"{DOMAIN}_{self.tablet.tablet_id}", self.async_write_ha_state))

    @property
    def available(self):
        return self.tablet.connection is not None

    @property
    def state(self):
        return MediaPlayerState(self.tablet.state["state"])

    @property
    def media_position(self):
        return self.tablet.state["position"]

    @property
    def media_position_updated_at(self):
        return self.tablet.updated_at

    @property
    def media_duration(self):
        return self.tablet.state["duration"]

    @property
    def media_title(self):
        return self.tablet.state["title"]

    @property
    def media_content_type(self):
        return MediaType.MUSIC

    @property
    def volume_level(self):
        return self.tablet.state["volume"]

    @property
    def extra_state_attributes(self):
        # tablet_id lets a HeimDash tablet skip its own player (e.g. for intercom announcements).
        return {"playback_error": self.tablet.state["error"], "tablet_id": self.tablet.tablet_id}

    async def async_play_media(self, media_type, media_id, **kwargs):
        title = ((kwargs.get("extra") or {}).get("metadata") or {}).get("title", "")
        # TTS and media browser hand over media-source:// IDs or relative /api/... paths; the tablet needs an
        # absolute, signed HTTP(S) URL.
        if media_source.is_media_source_id(media_id):
            sourced = await media_source.async_resolve_media(self.hass, media_id, self.entity_id)
            media_id = sourced.url
        try:
            media_id = async_process_play_media_url(self.hass, media_id)
        except Exception as err:  # e.g. NoURLAvailableError when HA has no internal URL configured
            raise HomeAssistantError(f"Media URL could not be resolved: {err}") from err
        self.tablet.command("play_media", url=media_id, title=str(title))

    async def async_browse_media(self, media_content_type=None, media_content_id=None) -> BrowseMedia:
        return await media_source.async_browse_media(
            self.hass, media_content_id,
            content_filter=lambda item: item.media_content_type.startswith("audio/"),
        )

    async def async_media_play(self):
        self.tablet.command("play")

    async def async_media_pause(self):
        self.tablet.command("pause")

    async def async_media_stop(self):
        self.tablet.command("stop")

    async def async_media_seek(self, position):
        self.tablet.command("seek", position=max(0, float(position)))

    async def async_set_volume_level(self, volume):
        self.tablet.command("volume", volume=max(0, min(1, float(volume))))

    async def async_turn_on(self):
        # A receiver is available while its authenticated tablet connection is open.
        pass

    async def async_turn_off(self):
        self.tablet.command("stop")
