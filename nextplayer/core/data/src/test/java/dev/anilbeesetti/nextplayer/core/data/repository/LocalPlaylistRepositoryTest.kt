package dev.anilbeesetti.nextplayer.core.data.repository

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import dev.anilbeesetti.nextplayer.core.database.MediaDatabase
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylist
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylistItem
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LocalPlaylistRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        MediaDatabase::class.java,
    ).build()
    private val repository = LocalPlaylistRepository(playlistDao = database.playlistDao())

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `replacePlaylistsOrder persists order across types and appends new ones at bottom`() =
        runTest {
            val localId = repository.create(name = "Local")
            val urlId = repository.createM3U(
                type = PlaylistType.M3U_URL,
                source = "https://example.com/channels.m3u",
                playlist = M3UPlaylist(
                    playlistName = "Channels",
                    items = listOf(element = M3UPlaylistItem(uri = "https://example.com/1")),
                ),
            )
            val fileId = repository.createM3U(
                type = PlaylistType.M3U_FILE,
                source = "content://docs/list.m3u",
                playlist = M3UPlaylist(
                    playlistName = "Imported",
                    items = listOf(element = M3UPlaylistItem(uri = "https://example.com/2")),
                ),
            )

            assertEquals(
                listOf(
                    localId,
                    urlId,
                    fileId,
                ),
                repository.observePlaylists().first().map { it.id },
            )

            repository.replacePlaylistsOrder(
                orderedPlaylistIds = listOf(
                    fileId,
                    localId,
                    urlId,
                ),
            )

            assertEquals(
                listOf(
                    fileId,
                    localId,
                    urlId,
                ),
                repository.observePlaylists().first().map { it.id },
            )

            val appendedId = repository.create(name = "Latest")

            assertEquals(
                listOf(
                    fileId,
                    localId,
                    urlId,
                    appendedId,
                ),
                repository.observePlaylists().first().map { it.id },
            )
        }

    @Test(expected = IllegalArgumentException::class)
    fun `replacePlaylistsOrder rejects duplicate playlist IDs`() = runTest {
        val firstId = repository.create(name = "One")
        val secondId = repository.create(name = "Two")

        repository.replacePlaylistsOrder(
            orderedPlaylistIds = listOf(
                firstId,
                firstId,
                secondId,
            ),
        )
    }

    @Test
    fun `migration 13 to 14 adds playlist position ordered by created_at and id`() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(RuntimeEnvironment.getApplication())
                .name(null)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(13) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL(
                                """
                                CREATE TABLE `playlist` (
                                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                    `name` TEXT NOT NULL,
                                    `type` TEXT NOT NULL,
                                    `source` TEXT,
                                    `created_at` INTEGER NOT NULL,
                                    `last_refreshed_at` INTEGER
                                )
                                """.trimIndent(),
                            )
                            db.execSQL(
                                "INSERT INTO playlist (id, name, type, created_at) " +
                                    "VALUES (10, 'B', 'LOCAL', 200)",
                            )
                            db.execSQL(
                                "INSERT INTO playlist (id, name, type, created_at) " +
                                    "VALUES (5, 'A', 'M3U_URL', 100)",
                            )
                            db.execSQL(
                                "INSERT INTO playlist (id, name, type, created_at) " +
                                    "VALUES (12, 'C', 'M3U_FILE', 200)",
                            )
                        }

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build(),
        )

        helper.use { openHelper ->
            val db = openHelper.writableDatabase
            MediaDatabase.MIGRATION_13_14.migrate(db = db)

            db.query(
                query = "SELECT id, position FROM playlist ORDER BY position, created_at, id",
            ).use { cursor ->
                val result = buildList {
                    while (cursor.moveToNext()) {
                        add(element = cursor.getLong(0) to cursor.getInt(1))
                    }
                }
                assertEquals(
                    listOf(
                        5L to 0,
                        10L to 1,
                        12L to 2,
                    ),
                    result,
                )
            }
        }
    }
}
