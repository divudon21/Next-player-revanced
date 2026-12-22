package dev.anilbeesetti.nextplayer.core.media.services

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.MediaStore
import dev.anilbeesetti.nextplayer.core.common.extensions.VIDEO_COLLECTION_URI
import dev.anilbeesetti.nextplayer.core.common.extensions.getMediaContentUri
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [30],
    manifest = Config.NONE,
)
class MediaStoreMediaServiceTest {
    private val scope = CoroutineScope(context = SupervisorJob() + Dispatchers.Default)
    private val context = RuntimeEnvironment.getApplication()
    private val provider = VideoProvider()
    private val service = MediaStoreMediaService(
        context = context,
        applicationScope = scope,
    )

    @Before
    fun setUp() {
        ShadowContentResolver.registerProviderInternal(
            "media",
            provider,
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `one-shot reads preserve missing volume failures`() {
        val failure = IllegalArgumentException("Volume external_primary not found")
        provider.failure = failure
        assertEquals(
            failure.message,
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { service.fetchVideos() }
            }.message,
        )
        assertEquals(
            failure.message,
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { service.fetchFolders() }
            }.message,
        )
    }

    @Test
    fun `observers recover after a missing volume becomes available`() = runBlocking {
        val video = File(
            context.cacheDir,
            "video.mp4",
        ).apply { writeText(text = "video") }
        try {
            val flows = listOf<Flow<List<*>>>(
                service.observeVideos(),
                service.observeFolders(),
                service.observeTrashVideos(),
            )
            for ((index, flow) in flows.withIndex()) {
                val volume = if (index == 1) "1234-5678" else "external_primary"
                provider.failure = IllegalArgumentException("Volume $volume not found")
                provider.video = video
                val emissions = Channel<List<*>>(Channel.UNLIMITED)
                val collector = launch { flow.collect { emissions.send(element = it) } }
                try {
                    withTimeout(timeMillis = 5_000) {
                        assertEquals(
                            emptyList<Any>(),
                            emissions.receive(),
                        )
                        provider.failure = null
                        context.contentResolver.notifyChange(
                            VIDEO_COLLECTION_URI,
                            null,
                        )
                        assertEquals(
                            1,
                            emissions.receive().size,
                        )
                    }
                } finally {
                    collector.cancelAndJoin()
                }
            }
        } finally {
            video.delete()
        }
    }

    @Test
    fun `other provider failures are preserved`() {
        for (failure in listOf(
            IllegalArgumentException("Invalid projection"),
            SecurityException("Permission denial"),
        )) {
            provider.failure = failure
            assertEquals(
                failure.message,
                assertThrows(failure.javaClass) {
                    runBlocking { service.observeVideos().first() }
                }.message,
            )
        }
        provider.failure = null
        provider.returnNull = true
        assertThrows(IllegalStateException::class.java) { runBlocking { service.fetchVideos() } }
    }

    @Test
    fun `queryVideos includes pending rows with size fallback and skips staging`() = runBlocking {
        val activePending = File(
            context.cacheDir,
            "active-download.mp4",
        ).apply { writeBytes(ByteArray(size = 16)) }
        val stagingPending = File(
            context.cacheDir,
            ".pending-1735000000-staging.mp4",
        ).apply { writeBytes(ByteArray(size = 16)) }
        val emptyPending = File(
            context.cacheDir,
            "empty-placeholder.mp4",
        ).apply { createNewFile() }
        try {
            provider.rows = listOf(
                RowSpec(
                    id = 10L,
                    file = activePending,
                    reportedSize = 0L,
                ),
                RowSpec(
                    id = 11L,
                    file = stagingPending,
                    reportedSize = 16L,
                ),
                RowSpec(
                    id = 12L,
                    file = emptyPending,
                    reportedSize = 0L,
                ),
            )

            val videos = service.fetchVideos()
            assertEquals(
                MediaStore.MATCH_INCLUDE,
                provider.lastQueryArgs?.getInt(MediaStore.QUERY_ARG_MATCH_PENDING),
            )
            assertEquals(
                listOf(
                    10L,
                    12L,
                ),
                videos.map { it.id },
            )
            assertEquals(
                16L,
                videos.first { it.id == 10L }.size,
            )
            assertEquals(
                0L,
                videos.first { it.id == 12L }.size,
            )
        } finally {
            activePending.delete()
            stagingPending.delete()
            emptyPending.delete()
        }
    }

    @Test
    fun `findVideo and getMediaContentUri request pending rows`() = runBlocking {
        val activePending = File(
            context.cacheDir,
            "pending-single.mp4",
        ).apply { writeBytes(ByteArray(size = 32)) }
        val stagingPending = File(
            context.cacheDir,
            ".pending-1735000000-single.mp4",
        ).apply { writeBytes(ByteArray(size = 32)) }
        try {
            provider.rows = listOf(
                RowSpec(
                    id = 42L,
                    file = activePending,
                    reportedSize = 0L,
                ),
            )
            val targetUri = ContentUris.withAppendedId(
                VIDEO_COLLECTION_URI,
                42L,
            )
            val resolved = service.findVideo(targetUri)
            assertEquals(
                MediaStore.MATCH_INCLUDE,
                provider.lastQueryArgs?.getInt(MediaStore.QUERY_ARG_MATCH_PENDING),
            )
            assertEquals(
                32L,
                resolved?.size,
            )

            provider.lastQueryArgs = null
            val contentUri = context.getMediaContentUri(Uri.fromFile(activePending))
            assertEquals(
                targetUri,
                contentUri,
            )
            assertEquals(
                MediaStore.MATCH_INCLUDE,
                provider.lastQueryArgs?.getInt(MediaStore.QUERY_ARG_MATCH_PENDING),
            )
            assertNull(context.getMediaContentUri(Uri.fromFile(stagingPending)))
        } finally {
            activePending.delete()
            stagingPending.delete()
        }
    }

    private data class RowSpec(
        val id: Long,
        val file: File,
        val reportedSize: Long = file.length(),
    )

    private class VideoProvider : ContentProvider() {
        @Volatile
        var failure: RuntimeException? = null
        var video: File? = null
        var rows: List<RowSpec> = emptyList()
        var returnNull = false
        var lastQueryArgs: Bundle? = null

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            queryArgs: Bundle?,
            cancellationSignal: CancellationSignal?,
        ): Cursor? {
            lastQueryArgs = queryArgs?.let(::Bundle)
            return super.query(
                uri,
                projection,
                queryArgs,
                cancellationSignal,
            )
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            failure?.let { throw it }
            if (returnNull) return null
            val effectiveProjection = projection ?: arrayOf(MediaStore.Video.Media._ID)
            return MatrixCursor(effectiveProjection).apply {
                val activeRows = rows.ifEmpty {
                    listOfNotNull(
                        video?.let {
                            RowSpec(
                                id = 1L,
                                file = it,
                            )
                        },
                    )
                }
                for (row in activeRows) {
                    val values = Array<Any?>(effectiveProjection.size) { index ->
                        when (effectiveProjection[index]) {
                            MediaStore.Video.Media._ID -> row.id
                            MediaStore.Video.Media.DATA -> row.file.path
                            MediaStore.Video.Media.DISPLAY_NAME -> row.file.name
                            MediaStore.Video.Media.DURATION -> 100L
                            MediaStore.Video.Media.HEIGHT -> 1080
                            MediaStore.Video.Media.WIDTH -> 1920
                            MediaStore.Video.Media.SIZE -> row.reportedSize
                            MediaStore.Video.Media.DATE_MODIFIED -> 1L
                            MediaStore.Video.Media.DATE_ADDED -> 2L
                            else -> null
                        }
                    }
                    addRow(values)
                }
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
            0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0
    }
}
