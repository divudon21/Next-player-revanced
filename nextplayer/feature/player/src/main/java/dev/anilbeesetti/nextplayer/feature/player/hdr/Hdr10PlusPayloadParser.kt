package dev.anilbeesetti.nextplayer.feature.player.hdr

import java.nio.ByteBuffer

/**
 * Detects SMPTE ST 2094-40 (HDR10+) dynamic metadata inside HEVC SEI payloads and
 * AV1 ITU-T T.35 metadata OBUs.
 */
internal object Hdr10PlusPayloadParser {

    private val HDR10_PLUS_HEADER = byteArrayOf(
        0xB5.toByte(), // itu_t_t35_country_code (USA)
        0x00.toByte(),
        0x3C.toByte(), // itu_t_t35_terminal_provider_code (Samsung)
        0x00.toByte(),
        0x01.toByte(), // itu_t_t35_terminal_provider_oriented_code
        0x04.toByte(), // application_identifier (ST 2094-40)
    )

    private const val MIN_TRAILING_PAYLOAD_BYTES = 8

    fun containsHdr10PlusMetadata(
        buffer: ByteBuffer,
        size: Int = buffer.remaining(),
    ): Boolean {
        val start = buffer.position()
        val end = minOf(
            buffer.limit(),
            start + size,
        )
        val byteCount = end - start
        val minLength = HDR10_PLUS_HEADER.size + 1 + MIN_TRAILING_PAYLOAD_BYTES
        if (byteCount < minLength) return false

        val duplicate = buffer.duplicate()
        val bytes = ByteArray(byteCount)
        duplicate.position(start)
        duplicate.get(bytes)
        return containsHdr10PlusMetadata(bytes = bytes)
    }

    fun containsHdr10PlusMetadata(
        bytes: ByteArray,
        length: Int = bytes.size,
    ): Boolean {
        val limit = minOf(
            bytes.size,
            length,
        )
        val minLength = HDR10_PLUS_HEADER.size + 1 + MIN_TRAILING_PAYLOAD_BYTES
        if (limit < minLength) return false

        val lastStart = limit - minLength
        for (index in 0..lastStart) {
            var matches = true
            for (offset in HDR10_PLUS_HEADER.indices) {
                if (bytes[index + offset] != HDR10_PLUS_HEADER[offset]) {
                    matches = false
                    break
                }
            }
            if (!matches) continue
            val applicationVersion = bytes[index + HDR10_PLUS_HEADER.size].toInt() and 0xFF
            if (applicationVersion == 0x00 || applicationVersion == 0x01) {
                return true
            }
        }
        return false
    }
}
