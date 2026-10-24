package de.homedash.data.ytmusic

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MusicCatalogTest {
    private val track = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"song-123"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist"}]}}}],"thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/cover.jpg"}]}}},"menu":{"watchEndpoint":{"videoId":"should-not-be-an-item"}}}}"""

    @Test fun parsesTracksAndContinuationWithoutMenuDuplicates() {
        val response = JSONObject("""{"continuationContents":{"musicPlaylistShelfContinuation":{"contents":[$track],"continuations":[{"nextContinuationData":{"continuation":"page-two"}}]}}}""")
        val page = MusicCatalog.parse(response)
        assertEquals(1, page.entries.size)
        assertEquals(MusicEntry("song-123", "Song", "Artist", "https://i.ytimg.com/cover.jpg", true), page.entries.single())
        assertEquals("page-two", page.continuation)
    }
    @Test fun albumWithPlayOverlayRemainsBrowsable() {
        val response = JSONObject("""{"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Album"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"MPRE-album","params":"album-params"}},"overlay":{"watchEndpoint":{"videoId":"first-song"}}}}]}""")
        val entry = MusicCatalog.parse(response).entries.single()
        assertFalse(entry.video)
        assertEquals("MPRE-album", entry.id)
        assertEquals("album-params", entry.params)
    }
    @Test fun preservesRepeatedTracksInPlaylistOrder() {
        assertEquals(listOf("song-123", "song-123"), MusicCatalog.parse(JSONObject("""{"contents":[$track,$track]}""")).entries.map { it.id })
    }
    @Test fun skipsMissingEndpointsAndUnplayableRows() {
        assertTrue(MusicCatalog.parse(JSONObject("""{"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Unavailable"}]}}}]}""")).entries.isEmpty())
    }
    @Test fun supportsTitleRunWatchEndpointAndCommandContinuation() {
        val page = MusicCatalog.parse(JSONObject("""{"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"A"},{"text":" song"}]},"navigationEndpoint":{"watchEndpoint":{"videoId":"abcdef12345"}}}},{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next"}}}}]}"""))
        assertTrue(page.entries.single().video)
        assertEquals("A song", page.entries.single().title)
        assertEquals("next", page.continuation)
    }
    @Test fun ignoresHeaderAndMenuItems() {
        val page = MusicCatalog.parse(JSONObject("""{"header":$track,"menu":$track,"contents":[$track]}"""))
        assertEquals(1, page.entries.size)
    }
    @Test fun requestsLargeArtwork() {
        assertEquals("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", MusicCatalog.largeArtwork("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj"))
        assertEquals("https://yt3.ggpht.com/abc=s544-c-k-c0x00ffffff-no-rj", MusicCatalog.largeArtwork("https://yt3.ggpht.com/abc=s120-c-k-c0x00ffffff-no-rj"))
        assertEquals("https://i.ytimg.com/vi/abc/hqdefault.jpg?sqp=1", MusicCatalog.largeArtwork("https://i.ytimg.com/vi/abc/default.jpg?sqp=1"))
        assertEquals("https://i.ytimg.com/vi/abc/sddefault.jpg", MusicCatalog.largeArtwork("https://i.ytimg.com/vi/abc/sddefault.jpg"))
    }
}
