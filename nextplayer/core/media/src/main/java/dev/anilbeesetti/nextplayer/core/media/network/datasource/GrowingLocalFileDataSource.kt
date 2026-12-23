package dev.anilbeesetti.nextplayer.core.media.network.datasource

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import dev.anilbeesetti.nextplayer.core.common.extensions.VIDEO_COLLECTION_URI
import java.io.File
import java.io.InterruptedIOException

internal data class LocalFileSnapshot(
    val sizeBytes: Long = C.LENGTH_UNSET.toLong(),
    val lastModifiedMs: Long = 0L,
    val isPending: Boolean = false,
)

internal fun interface LocalFileStateProvider {
    fun snapshot(uri: Uri): LocalFileSnapshot
}

internal class AndroidLocalFileStateProvider(private val context: Context) :
    LocalFileStateProvider {
    override fun snapshot(uri: Uri): LocalFileSnapshot = when {
        Util.isLocalFileUri(uri) && uri.path?.startsWith(prefix = "/android_asset/") != true -> {
            val path = uri.path
            val file = path?.let(::File)?.takeIf { it.exists() }
            val isPending = path?.let { queryIsPendingByPath(path = it) } ?: false
            LocalFileSnapshot(
                sizeBytes = file?.length() ?: C.LENGTH_UNSET.toLong(),
                lastModifiedMs = file?.lastModified() ?: 0L,
                isPending = isPending,
            )
        }

        ContentResolver.SCHEME_CONTENT.equals(
            uri.scheme,
            ignoreCase = true,
        ) -> snapshotContentUri(uri = uri)

        else -> LocalFileSnapshot()
    }

    private fun snapshotContentUri(uri: Uri): LocalFileSnapshot {
        var resolvedFile: File? = null
        var storeSize = C.LENGTH_UNSET.toLong()
        var dateModifiedMs = 0L
        var isPending = false

        if (uri.authority == MediaStore.AUTHORITY) {
            val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                arrayOf(
                    MediaStore.MediaColumns.DATA,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.IS_PENDING,
                )
            } else {
                arrayOf(
                    MediaStore.MediaColumns.DATA,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                )
            }
            try {
                queryMediaStoreRow(
                    uri = uri,
                    projection = projection,
                    selection = null,
                    selectionArgs = null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val dataIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                        if (dataIndex >= 0) {
                            resolvedFile = cursor.getString(dataIndex)?.let(::File)
                                ?.takeIf { it.exists() }
                        }
                        val sizeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                        if (sizeIndex >= 0) {
                            storeSize = cursor.getLong(sizeIndex)
                                .takeIf { it > 0L } ?: C.LENGTH_UNSET.toLong()
                        }
                        val modifiedIndex =
                            cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                        if (modifiedIndex >= 0) {
                            dateModifiedMs = cursor.getLong(modifiedIndex) * 1_000L
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val pendingIndex =
                                cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                            if (pendingIndex >= 0) {
                                isPending = cursor.getInt(pendingIndex) == 1
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Fall back to AssetFileDescriptor size probing below.
            }
        }

        val file = resolvedFile
        if (file != null) {
            return LocalFileSnapshot(
                sizeBytes = file.length(),
                lastModifiedMs = file.lastModified().takeIf { it > 0L } ?: dateModifiedMs,
                isPending = isPending,
            )
        }

        val afdSize = try {
            context.contentResolver.openAssetFileDescriptor(
                uri,
                "r",
            )?.use { afd ->
                afd.length.takeIf { it >= 0L } ?: C.LENGTH_UNSET.toLong()
            } ?: C.LENGTH_UNSET.toLong()
        } catch (_: Exception) {
            C.LENGTH_UNSET.toLong()
        }

        return LocalFileSnapshot(
            sizeBytes = if (afdSize != C.LENGTH_UNSET.toLong()) afdSize else storeSize,
            lastModifiedMs = dateModifiedMs,
            isPending = isPending,
        )
    }

    private fun queryIsPendingByPath(path: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            queryMediaStoreRow(
                uri = VIDEO_COLLECTION_URI,
                projection = arrayOf(MediaStore.MediaColumns.IS_PENDING),
                selection = "${MediaStore.Video.Media.DATA} = ?",
                selectionArgs = arrayOf(path),
            )?.use { cursor ->
                cursor.moveToFirst() && cursor.getInt(0) == 1
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun queryMediaStoreRow(
        uri: Uri,
        projection: Array<String>,
        selection: String?,
        selectionArgs: Array<String>?,
    ): Cursor? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
            val queryArgs = Bundle().apply {
                putInt(
                    MediaStore.QUERY_ARG_MATCH_PENDING,
                    MediaStore.MATCH_INCLUDE,
                )
                if (selection != null) {
                    putString(
                        ContentResolver.QUERY_ARG_SQL_SELECTION,
                        selection,
                    )
                }
                if (selectionArgs != null) {
                    putStringArray(
                        ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                        selectionArgs,
                    )
                }
            }
            context.contentResolver.query(
                uri,
                projection,
                queryArgs,
                null,
            )
        }

        Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
            @Suppress("DEPRECATION")
            val pendingUri = MediaStore.setIncludePending(uri)
            context.contentResolver.query(
                pendingUri,
                projection,
                selection,
                selectionArgs,
                null,
            )
        }

        else -> {
            context.contentResolver.query(
                uri,
                projection,
                selection,
                selectionArgs,
                null,
            )
        }
    }
}

/**
 * Wraps a local `DataSource` (such as Media3's [androidx.media3.datasource.DefaultDataSource]) so
 * actively growing `file://` and `content://` downloads continue reading seamlessly past the
 * length snapshotted at [open].
 *
 * Static completed files and paused downloads exit at EOF with zero artificial delay.
 */
@UnstableApi
internal class GrowingLocalFileDataSource(
    private val delegateFactory: () -> DataSource,
    private val stateProvider: LocalFileStateProvider,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val wallClockMs: () -> Long = System::currentTimeMillis,
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val recentWriteWindowMs: Long = DEFAULT_RECENT_WRITE_WINDOW_MS,
) : BaseDataSource(false) {

    private var delegate: DataSource? = null
    private var opened = false
    private var rootSpec: DataSpec? = null
    private var currentPosition = 0L
    private var targetEndPosition = C.LENGTH_UNSET.toLong()
    private var isTailCapable = false
    private var isPendingOnOpen = false
    private var initialLastModifiedMs = 0L
    private var lastObservedSize = C.LENGTH_UNSET.toLong()
    private var lastGrowthElapsedMs = 0L
    private var hasObservedGrowth = false
    private var reopenedPositionAtZeroRead = C.INDEX_UNSET.toLong()
    private var reopenedLiveSize = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        hasObservedGrowth = false
        reopenedPositionAtZeroRead = C.INDEX_UNSET.toLong()
        reopenedLiveSize = C.LENGTH_UNSET.toLong()
        rootSpec = dataSpec
        currentPosition = dataSpec.position
        targetEndPosition = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            C.LENGTH_UNSET.toLong()
        } else {
            dataSpec.position + dataSpec.length
        }

        val source = delegateFactory()
        val remaining = try {
            source.open(dataSpec)
        } catch (t: Throwable) {
            runCatching { source.close() }
            rootSpec = null
            throw t
        }
        delegate = source
        opened = true

        isTailCapable = isTailCapableLocalUri(dataSpec.uri)
        if (isTailCapable) {
            val snapshot = stateProvider.snapshot(dataSpec.uri)
            isPendingOnOpen = snapshot.isPending
            initialLastModifiedMs = snapshot.lastModifiedMs
            val openedLength = if (remaining != C.LENGTH_UNSET.toLong()) {
                dataSpec.position + remaining
            } else {
                snapshot.sizeBytes
            }
            lastObservedSize = maxOf(
                openedLength,
                snapshot.sizeBytes,
            )
            lastGrowthElapsedMs = clockMs()
        } else {
            isPendingOnOpen = false
            initialLastModifiedMs = 0L
            lastObservedSize = C.LENGTH_UNSET.toLong()
        }

        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (targetEndPosition != C.LENGTH_UNSET.toLong() && currentPosition >= targetEndPosition) {
            return C.RESULT_END_OF_INPUT
        }

        while (true) {
            val source = checkNotNull(value = delegate) { "read() before open()" }
            val toRead = if (targetEndPosition != C.LENGTH_UNSET.toLong()) {
                minOf(
                    length.toLong(),
                    targetEndPosition - currentPosition,
                ).toInt()
            } else {
                length
            }
            if (toRead <= 0) return C.RESULT_END_OF_INPUT

            val bytesRead = source.read(
                buffer,
                offset,
                toRead,
            )
            if (bytesRead > 0) {
                reopenedPositionAtZeroRead = C.INDEX_UNSET.toLong()
                currentPosition += bytesRead
                bytesTransferred(bytesRead)
                if (isTailCapable &&
                    lastObservedSize != C.LENGTH_UNSET.toLong() &&
                    currentPosition > lastObservedSize
                ) {
                    lastObservedSize = currentPosition
                    hasObservedGrowth = true
                    lastGrowthElapsedMs = clockMs()
                }
                return bytesRead
            }

            if (!isTailCapable) return C.RESULT_END_OF_INPUT
            if (targetEndPosition != C.LENGTH_UNSET.toLong() &&
                currentPosition >= targetEndPosition
            ) {
                return C.RESULT_END_OF_INPUT
            }
            if (!tryAdvanceAtEof()) {
                return C.RESULT_END_OF_INPUT
            }
        }
    }

    override fun getUri(): Uri? = delegate?.uri ?: rootSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        rootSpec = null
        val current = delegate
        delegate = null
        try {
            current?.close()
        } finally {
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun tryAdvanceAtEof(): Boolean {
        val spec = rootSpec ?: return false
        var waitDeadlineMs: Long? = null

        while (true) {
            if (Thread.currentThread().isInterrupted) {
                throw InterruptedIOException("Interrupted while tailing growing local file")
            }

            val snapshot = stateProvider.snapshot(spec.uri)
            val liveSize = snapshot.sizeBytes
            if (liveSize > currentPosition &&
                (currentPosition != reopenedPositionAtZeroRead || liveSize > reopenedLiveSize)
            ) {
                if (lastObservedSize != C.LENGTH_UNSET.toLong() && liveSize > lastObservedSize) {
                    hasObservedGrowth = true
                }
                lastObservedSize = liveSize
                lastGrowthElapsedMs = clockMs()
                isPendingOnOpen = snapshot.isPending || isPendingOnOpen
                reopenedPositionAtZeroRead = currentPosition
                reopenedLiveSize = liveSize
                return reopenAt(position = currentPosition)
            }

            if (!shouldWaitForMoreBytes(snapshot = snapshot)) {
                return false
            }

            val now = clockMs()
            val deadline = waitDeadlineMs ?: (now + idleTimeoutMs).also { waitDeadlineMs = it }
            val remainingWaitMs = deadline - now
            if (remainingWaitMs <= 0L) {
                return false
            }

            try {
                Thread.sleep(
                    minOf(
                        pollIntervalMs,
                        remainingWaitMs,
                    ),
                )
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException("Interrupted while tailing growing local file")
                    .apply { initCause(interrupted) }
            }
        }
    }

    private fun shouldWaitForMoreBytes(snapshot: LocalFileSnapshot): Boolean {
        val nowElapsed = clockMs()
        if (hasObservedGrowth && (nowElapsed - lastGrowthElapsedMs) <= idleTimeoutMs) {
            return true
        }
        if (snapshot.lastModifiedMs > initialLastModifiedMs) {
            return true
        }
        if (snapshot.isPending) {
            if (snapshot.lastModifiedMs <= 0L) return true
            return (wallClockMs() - snapshot.lastModifiedMs) <= recentWriteWindowMs
        }
        return false
    }

    private fun reopenAt(position: Long): Boolean {
        val spec = rootSpec ?: return false
        val remainingLength = if (targetEndPosition != C.LENGTH_UNSET.toLong()) {
            targetEndPosition - position
        } else {
            C.LENGTH_UNSET.toLong()
        }
        if (remainingLength == 0L) return false

        val nextSpec = spec.buildUpon()
            .setPosition(position)
            .setLength(remainingLength)
            .build()
        val oldDelegate = delegate
        delegate = null
        runCatching { oldDelegate?.close() }

        val nextDelegate = delegateFactory()
        return try {
            nextDelegate.open(nextSpec)
            delegate = nextDelegate
            true
        } catch (e: DataSourceException) {
            runCatching { nextDelegate.close() }
            if (e.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) {
                false
            } else {
                throw e
            }
        } catch (t: Throwable) {
            runCatching { nextDelegate.close() }
            throw t
        }
    }

    private fun isTailCapableLocalUri(uri: Uri): Boolean {
        if (uri == Uri.EMPTY) return false
        if (Util.isLocalFileUri(uri)) {
            return uri.path?.startsWith(prefix = "/android_asset/") != true
        }
        return ContentResolver.SCHEME_CONTENT.equals(
            uri.scheme,
            ignoreCase = true,
        )
    }

    companion object {
        internal const val DEFAULT_POLL_INTERVAL_MS = 150L
        internal const val DEFAULT_IDLE_TIMEOUT_MS = 2_500L
        internal const val DEFAULT_RECENT_WRITE_WINDOW_MS = 5_000L
    }
}
