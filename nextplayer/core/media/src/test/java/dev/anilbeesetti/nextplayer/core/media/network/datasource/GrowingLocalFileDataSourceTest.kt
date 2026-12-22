package dev.anilbeesetti.nextplayer.core.media.network.datasource

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InterruptedIOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [30],
    manifest = Config.NONE,
)
class GrowingLocalFileDataSourceTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `static completed file finishes at EOF without polling delay`() {
        val file = File(
            context.cacheDir,
            "static-complete.bin",
        )
        val payload = ByteArray(size = 1024) { (it % 251).toByte() }
        file.writeBytes(payload)
        try {
            val defaultFactory = DefaultDataSource.Factory(context)
            val dataSource = GrowingLocalFileDataSource(
                delegateFactory = { defaultFactory.createDataSource() },
                stateProvider = LocalFileStateProvider {
                    LocalFileSnapshot(
                        sizeBytes = file.length(),
                        lastModifiedMs = file.lastModified(),
                        isPending = false,
                    )
                },
                pollIntervalMs = 50L,
                idleTimeoutMs = 2_000L,
            )

            val startNs = System.nanoTime()
            dataSource.open(DataSpec(Uri.fromFile(file)))
            val actual = readAll(dataSource = dataSource)
            dataSource.close()
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

            assertArrayEquals(
                payload,
                actual,
            )
            assertTrue(
                "Static file took ${elapsedMs}ms at EOF",
                elapsedMs < 300L,
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun `growing pending file reads appended bytes with continuous transfer`() {
        val file = File(
            context.cacheDir,
            "growing-pending.bin",
        )
        val firstChunk = ByteArray(size = 1024) { (it and 0x7F).toByte() }
        val secondChunk = ByteArray(size = 1024) { ((it + 37) and 0x7F).toByte() }
        file.writeBytes(firstChunk)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val isPending = AtomicBoolean(true)
            val defaultFactory = DefaultDataSource.Factory(context)
            val dataSource = GrowingLocalFileDataSource(
                delegateFactory = { defaultFactory.createDataSource() },
                stateProvider = LocalFileStateProvider {
                    LocalFileSnapshot(
                        sizeBytes = file.length(),
                        lastModifiedMs = System.currentTimeMillis(),
                        isPending = isPending.get(),
                    )
                },
                pollIntervalMs = 20L,
                idleTimeoutMs = 400L,
            )

            val initCount = AtomicInteger(0)
            val startCount = AtomicInteger(0)
            val endCount = AtomicInteger(0)
            val transferredBytes = AtomicLong(0L)
            dataSource.addTransferListener(
                object : TransferListener {
                    override fun onTransferInitializing(
                        source: DataSource,
                        dataSpec: DataSpec,
                        isNetwork: Boolean,
                    ) {
                        initCount.incrementAndGet()
                    }

                    override fun onTransferStart(
                        source: DataSource,
                        dataSpec: DataSpec,
                        isNetwork: Boolean,
                    ) {
                        startCount.incrementAndGet()
                    }

                    override fun onBytesTransferred(
                        source: DataSource,
                        dataSpec: DataSpec,
                        isNetwork: Boolean,
                        bytesTransferred: Int,
                    ) {
                        transferredBytes.addAndGet(bytesTransferred.toLong())
                    }

                    override fun onTransferEnd(
                        source: DataSource,
                        dataSpec: DataSpec,
                        isNetwork: Boolean,
                    ) {
                        endCount.incrementAndGet()
                    }
                },
            )

            val firstChunkReadLatch = CountDownLatch(1)
            executor.execute {
                assertTrue(
                    firstChunkReadLatch.await(
                        5,
                        TimeUnit.SECONDS,
                    ),
                )
                Thread.sleep(50L)
                FileOutputStream(
                    file,
                    true,
                ).use { out ->
                    out.write(secondChunk)
                    out.flush()
                }
                Thread.sleep(40L)
                isPending.set(false)
            }

            dataSource.open(DataSpec(Uri.fromFile(file)))
            val buffer = ByteArray(size = 256)
            val output = ByteArrayOutputStream()
            while (output.size() < firstChunk.size) {
                val read = dataSource.read(
                    buffer,
                    0,
                    min(
                        buffer.size,
                        firstChunk.size - output.size(),
                    ),
                )
                assertTrue(read > 0)
                output.write(
                    buffer,
                    0,
                    read,
                )
            }
            firstChunkReadLatch.countDown()

            while (true) {
                val read = dataSource.read(
                    buffer,
                    0,
                    buffer.size,
                )
                if (read == C.RESULT_END_OF_INPUT) break
                output.write(
                    buffer,
                    0,
                    read,
                )
            }
            dataSource.close()

            assertArrayEquals(
                firstChunk + secondChunk,
                output.toByteArray(),
            )
            assertEquals(
                1,
                initCount.get(),
            )
            assertEquals(
                1,
                startCount.get(),
            )
            assertEquals(
                1,
                endCount.get(),
            )
            assertEquals(
                2048L,
                transferredBytes.get(),
            )
        } finally {
            executor.shutdownNow()
            file.delete()
        }
    }

    @Test
    fun `paused stale pending file returns EOF immediately`() {
        val file = File(
            context.cacheDir,
            "stale-pending.bin",
        )
        val payload = ByteArray(size = 512) { 0x2A }
        file.writeBytes(payload)
        try {
            val nowMs = 1_700_000_000_000L
            val defaultFactory = DefaultDataSource.Factory(context)
            val dataSource = GrowingLocalFileDataSource(
                delegateFactory = { defaultFactory.createDataSource() },
                stateProvider = LocalFileStateProvider {
                    LocalFileSnapshot(
                        sizeBytes = file.length(),
                        lastModifiedMs = nowMs - 600_000L,
                        isPending = true,
                    )
                },
                wallClockMs = { nowMs },
                pollIntervalMs = 100L,
                idleTimeoutMs = 3_000L,
                recentWriteWindowMs = 5_000L,
            )

            val startNs = System.nanoTime()
            dataSource.open(DataSpec(Uri.fromFile(file)))
            val actual = readAll(dataSource = dataSource)
            dataSource.close()
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

            assertArrayEquals(
                payload,
                actual,
            )
            assertTrue(
                "Stale pending file waited ${elapsedMs}ms at EOF",
                elapsedMs < 300L,
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun `interruption during active pending wait throws InterruptedIOException promptly`() {
        val file = File(
            context.cacheDir,
            "interrupted-pending.bin",
        )
        file.writeBytes(ByteArray(size = 256) { 0x11 })
        val executor = Executors.newSingleThreadExecutor()
        try {
            val nowMs = 1_700_000_000_000L
            val defaultFactory = DefaultDataSource.Factory(context)
            val dataSource = GrowingLocalFileDataSource(
                delegateFactory = { defaultFactory.createDataSource() },
                stateProvider = LocalFileStateProvider {
                    LocalFileSnapshot(
                        sizeBytes = file.length(),
                        lastModifiedMs = nowMs,
                        isPending = true,
                    )
                },
                wallClockMs = { nowMs },
                pollIntervalMs = 200L,
                idleTimeoutMs = 5_000L,
            )

            val waitingStarted = CountDownLatch(1)
            val interruptedCaught = CountDownLatch(1)
            val future = executor.submit {
                try {
                    dataSource.open(DataSpec(Uri.fromFile(file)))
                    val buf = ByteArray(size = 256)
                    assertEquals(
                        256,
                        dataSource.read(
                            buf,
                            0,
                            buf.size,
                        ),
                    )
                    waitingStarted.countDown()
                    dataSource.read(
                        buf,
                        0,
                        buf.size,
                    )
                } catch (_: InterruptedIOException) {
                    interruptedCaught.countDown()
                } finally {
                    runCatching { dataSource.close() }
                }
            }

            assertTrue(
                waitingStarted.await(
                    3,
                    TimeUnit.SECONDS,
                ),
            )
            Thread.sleep(40L)
            future.cancel(true)
            assertTrue(
                interruptedCaught.await(
                    1,
                    TimeUnit.SECONDS,
                ),
            )
        } finally {
            executor.shutdownNow()
            file.delete()
        }
    }

    @Test
    fun `bounded DataSpec stops at requested length even when file grows further`() {
        val file = File(
            context.cacheDir,
            "bounded-growing.bin",
        )
        val part1 = ByteArray(size = 512) { 0x01 }
        val part2 = ByteArray(size = 1024) { 0x02 }
        file.writeBytes(part1)
        try {
            val defaultFactory = DefaultDataSource.Factory(context)
            val dataSource = GrowingLocalFileDataSource(
                delegateFactory = { defaultFactory.createDataSource() },
                stateProvider = LocalFileStateProvider {
                    LocalFileSnapshot(
                        sizeBytes = file.length(),
                        lastModifiedMs = System.currentTimeMillis(),
                        isPending = true,
                    )
                },
                pollIntervalMs = 20L,
                idleTimeoutMs = 500L,
            )
            dataSource.open(
                DataSpec.Builder()
                    .setUri(Uri.fromFile(file))
                    .setPosition(0L)
                    .setLength(1024L)
                    .build(),
            )
            FileOutputStream(
                file,
                true,
            ).use { it.write(part2) }
            val readBytes = readAll(dataSource = dataSource)
            dataSource.close()

            assertEquals(
                1024,
                readBytes.size,
            )
            assertArrayEquals(
                part1 + part2.copyOf(newSize = 512),
                readBytes,
            )
        } finally {
            file.delete()
        }
    }

    private fun readAll(dataSource: DataSource): ByteArray {
        val buffer = ByteArray(size = 256)
        val output = ByteArrayOutputStream()
        while (true) {
            val read = dataSource.read(
                buffer,
                0,
                buffer.size,
            )
            if (read == C.RESULT_END_OF_INPUT) break
            output.write(
                buffer,
                0,
                read,
            )
        }
        return output.toByteArray()
    }
}
