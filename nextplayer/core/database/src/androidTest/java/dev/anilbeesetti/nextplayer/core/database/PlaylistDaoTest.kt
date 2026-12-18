package dev.anilbeesetti.nextplayer.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.anilbeesetti.nextplayer.core.database.dao.PlaylistDao
import dev.anilbeesetti.nextplayer.core.database.entities.PlaylistEntity
import dev.anilbeesetti.nextplayer.core.database.entities.PlaylistItemEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistDaoTest {
    private lateinit var database: MediaDatabase
    private lateinit var dao: PlaylistDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            MediaDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.playlistDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun createAllowsDuplicateNamesAndDeduplicatesVideos() = runTest {
        val firstId = dao.createPlaylist(
            name = "Movies",
            uris = listOf(
                "content://one",
                "content://one",
                "content://two",
            ),
        )
        dao.createPlaylist(
            name = "Movies",
            uris = emptyList(),
        )

        val summaries = dao.observeSummaries().first()

        assertEquals(
            listOf(
                "Movies",
                "Movies",
            ),
            summaries.map { it.name },
        )
        assertEquals(
            2,
            summaries.first { it.id == firstId }.itemCount,
        )
        assertEquals(
            listOf(
                "content://one",
                "content://two",
            ),
            dao.getItems(playlistId = firstId).map { it.uri },
        )
    }

    @Test
    fun renameRemoveAndReorderKeepContiguousPositions() = runTest {
        val playlistId = dao.createPlaylist(
            name = "Before",
            uris = listOf(
                "content://one",
                "content://two",
                "content://three",
            ),
        )

        dao.renamePlaylist(
            playlistId = playlistId,
            name = "After",
        )
        dao.removeItem(
            playlistId = playlistId,
            uri = "content://two",
        )
        dao.replaceOrder(
            playlistId = playlistId,
            orderedUris = listOf(
                "content://three",
                "content://one",
            ),
        )

        val playlist = dao.observePlaylist(playlistId = playlistId).first()
        assertEquals(
            "After",
            playlist?.playlist?.name,
        )
        assertEquals(
            listOf(
                "content://three",
                "content://one",
            ),
            dao.getItems(playlistId = playlistId).map { it.uri },
        )
        assertEquals(
            listOf(
                0,
                1,
            ),
            dao.getItems(playlistId = playlistId).map { it.position },
        )
    }

    @Test
    fun cleanupRemovesMissingVideosAndDeleteCascades() = runTest {
        val firstId = dao.createPlaylist(
            name = "First",
            uris = listOf(
                "content://one",
                "content://missing",
            ),
        )
        val secondId = dao.createPlaylist(
            name = "Second",
            uris = listOf(
                "content://missing",
                "content://two",
            ),
        )

        dao.removeMissingLocalItems(
            existingUris = setOf(
                "content://one",
                "content://two",
            ),
        )

        assertEquals(
            listOf(element = "content://one"),
            dao.getItems(playlistId = firstId).map { it.uri },
        )
        assertEquals(
            listOf(element = "content://two"),
            dao.getItems(playlistId = secondId).map { it.uri },
        )
        assertEquals(
            listOf(element = 0),
            dao.getItems(playlistId = firstId).map { it.position },
        )
        assertEquals(
            listOf(element = 0),
            dao.getItems(playlistId = secondId).map { it.position },
        )

        dao.deletePlaylist(playlistId = firstId)
        assertEquals(
            emptyList<Any>(),
            dao.getItems(playlistId = firstId),
        )
    }

    @Test
    fun lastPlayedTimestampsRetainThePreviousItemAfterTheNewestIsRemoved() = runTest {
        val playlistId = dao.createPlaylist(
            name = "Movies",
            uris = listOf(
                "content://one",
                "content://two",
            ),
        )

        dao.markItemPlayed(
            playlistId = playlistId,
            uri = "content://one",
            playedAt = 100,
        )
        dao.markItemPlayed(
            playlistId = playlistId,
            uri = "content://two",
            playedAt = 200,
        )
        assertEquals(
            listOf(
                100L,
                200L,
            ),
            dao.getItems(playlistId = playlistId).map { it.lastPlayedAt },
        )

        dao.removeItem(
            playlistId = playlistId,
            uri = "content://two",
        )
        assertEquals(
            listOf(element = "content://one" to 100L),
            dao.getItems(playlistId = playlistId).map { it.uri to it.lastPlayedAt },
        )
    }

    @Test
    fun playlistItemTableStoresIdentityMetadataAndPlaybackTimestamp() {
        val columns = database.openHelper.readableDatabase
            .query(query = "PRAGMA table_info(`playlist_item`)")
            .use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(1))
                }
            }

        assertEquals(
            setOf(
                "playlist_id",
                "uri",
                "position",
                "title",
                "tvg_logo",
                "duration",
                "group_title",
                "last_played_at",
            ),
            columns,
        )
    }

    @Test
    fun linkedRefreshReplacesMetadataAndPreservesMatchingPlaybackHistory() = runTest {
        val playlistId = dao.createM3UPlaylist(
            playlist = PlaylistEntity(
                name = "Channels",
                type = "M3U_URL",
                source = "https://example.com/list.m3u",
            ),
            items = listOf(
                PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/one",
                    position = 0,
                    title = "Before",
                ),
                PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/removed",
                    position = 1,
                ),
            ),
        )
        dao.markItemPlayed(
            playlistId = playlistId,
            uri = "https://example.com/one",
            playedAt = 123,
        )

        dao.replaceM3UItems(
            playlistId = playlistId,
            items = listOf(
                PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/new",
                    position = 0,
                    title = "New",
                ),
                PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/one",
                    position = 1,
                    title = "After",
                    tvgLogo = "https://example.com/logo.png",
                    duration = 42,
                    groupTitle = "News",
                ),
            ),
            refreshedAt = 999,
        )

        val playlist = dao.getPlaylist(playlistId = playlistId)
        assertEquals(
            999L,
            playlist?.playlist?.lastRefreshedAt,
        )
        assertEquals(
            listOf(
                "https://example.com/new",
                "https://example.com/one",
            ),
            playlist?.items?.sortedBy { it.position }?.map { it.uri },
        )
        val retained = playlist?.items?.single { it.uri.endsWith(suffix = "/one") }
        assertEquals(
            "After",
            retained?.title,
        )
        assertEquals(
            "https://example.com/logo.png",
            retained?.tvgLogo,
        )
        assertEquals(
            42,
            retained?.duration,
        )
        assertEquals(
            "News",
            retained?.groupTitle,
        )
        assertEquals(
            123L,
            retained?.lastPlayedAt,
        )
    }

    @Test
    fun missingMediaCleanupIgnoresLinkedPlaylists() = runTest {
        val linkedId = dao.createM3UPlaylist(
            playlist = PlaylistEntity(
                name = "Channels",
                type = "M3U_URL",
                source = "https://example.com/list.m3u",
            ),
            items = listOf(
                element = PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/live",
                    position = 0,
                ),
            ),
        )

        dao.removeMissingLocalItems(existingUris = emptySet())

        assertEquals(
            listOf(element = "https://example.com/live"),
            dao.getItems(playlistId = linkedId).map { it.uri },
        )
    }

    @Test
    fun deletingPlaylistEntityCascadesThroughForeignKey() = runTest {
        val playlistId = dao.insertPlaylist(playlist = PlaylistEntity(name = "Movies"))
        dao.addItems(
            playlistId = playlistId,
            uris = listOf(element = "content://one"),
        )

        dao.deletePlaylist(playlistId = playlistId)

        assertEquals(
            emptyList<Any>(),
            dao.getItems(playlistId = playlistId),
        )
    }

    @Test
    fun updateM3UUrlPlaylistUpdatesNameSourceItemsAndPreservesPlayedHistory() = runTest {
        val playlistId = dao.createM3UPlaylist(
            playlist = PlaylistEntity(
                name = "Old Channels",
                type = "M3U_URL",
                source = "https://example.com/old.m3u",
                lastRefreshedAt = 100L,
            ),
            items = listOf(
                PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/kept",
                    position = 0,
                    title = "Old Title",
                ),
                PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/dropped",
                    position = 1,
                ),
            ),
        )
        dao.markItemPlayed(
            playlistId = playlistId,
            uri = "https://example.com/kept",
            playedAt = 555L,
        )

        dao.updateM3UUrlPlaylist(
            playlistId = playlistId,
            name = "New Channels",
            source = "https://example.com/new.m3u",
            items = listOf(
                PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/added",
                    position = 0,
                    title = "Added",
                ),
                PlaylistItemEntity(
                    playlistId = 0,
                    uri = "https://example.com/kept",
                    position = 1,
                    title = "Updated Title",
                ),
            ),
            refreshedAt = 999L,
        )

        val summary = dao.observeSummaries().first().single()
        assertEquals(
            "New Channels",
            summary.name,
        )
        assertEquals(
            "https://example.com/new.m3u",
            summary.source,
        )
        assertEquals(
            2,
            summary.itemCount,
        )
        assertEquals(
            999L,
            summary.lastRefreshedAt,
        )

        val playlist = dao.getPlaylist(playlistId = playlistId)
        assertEquals(
            "https://example.com/new.m3u",
            playlist?.playlist?.source,
        )
        assertEquals(
            555L,
            playlist?.items?.single { it.uri == "https://example.com/kept" }?.lastPlayedAt,
        )
    }

    @Test
    fun replacePlaylistsOrderPersistsCustomOrderAndAppendsNewPlaylistsAtBottom() = runTest {
        val firstId = dao.createPlaylist(
            name = "First",
            uris = emptyList(),
        )
        val secondId = dao.createM3UPlaylist(
            playlist = PlaylistEntity(
                name = "Second M3U",
                type = "M3U_URL",
                source = "https://example.com/list.m3u",
            ),
            items = emptyList(),
        )
        val thirdId = dao.createPlaylist(
            name = "Third",
            uris = emptyList(),
        )

        dao.replacePlaylistsOrder(
            orderedPlaylistIds = listOf(
                thirdId,
                firstId,
                secondId,
            ),
        )

        assertEquals(
            listOf(
                thirdId,
                firstId,
                secondId,
            ),
            dao.observeSummaries().first().map { it.id },
        )

        val fourthId = dao.createPlaylist(
            name = "Fourth",
            uris = emptyList(),
        )

        assertEquals(
            listOf(
                thirdId,
                firstId,
                secondId,
                fourthId,
            ),
            dao.observeSummaries().first().map { it.id },
        )
    }
}
