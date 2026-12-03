package com.obsidian.tvbrowser.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * Unwraps PNG-disguised HLS video segments (`\x89PNG...IEND<TS/fMP4>`),
 * matching AnantPlay's `Unpng` + `PlayerActivity.Unwrapped` DataSource.
 */
object AnantUnpng {

    val SIG: ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47,
        0x0D, 0x0A, 0x1A, 0x0A
    )
    const val MAX: Int = 16 shl 20

    fun isPng(head: ByteArray, len: Int): Boolean {
        if (len < SIG.size) return false
        for (i in SIG.indices) {
            if (head[i] != SIG[i]) return false
        }
        return true
    }

    /**
     * If [data] starts with a PNG header followed by video bytes (either directly after `IEND`
     * or via MPEG-TS triple-sync packets), returns only the unwrapped media bytes; otherwise `null`.
     */
    fun unwrap(data: ByteArray): ByteArray? {
        if (!isPng(data, data.size)) return null

        // Walk PNG chunks cleanly from offset 8 to find IEND
        var pos = SIG.size
        while (pos + 12 <= data.size) {
            val len = ((data[pos].toInt() and 0xFF) shl 24) or
                ((data[pos + 1].toInt() and 0xFF) shl 16) or
                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                (data[pos + 3].toInt() and 0xFF)
            if (len < 0) break
            val isIend = data[pos + 4] == 'I'.code.toByte() &&
                data[pos + 5] == 'E'.code.toByte() &&
                data[pos + 6] == 'N'.code.toByte() &&
                data[pos + 7] == 'D'.code.toByte()
            val next = pos.toLong() + 12L + len.toLong()
            if (next > data.size) break
            if (isIend) {
                val after = next.toInt()
                return if (after < data.size && looksLikeVideo(data, after)) {
                    data.copyOfRange(after, data.size)
                } else {
                    null
                }
            }
            pos = next.toInt()
        }

        // Fallback: truncated/fake PNG prefix followed by 188-byte MPEG-TS packets
        val limit = data.size - 377
        var i = SIG.size
        while (i <= limit) {
            if (data[i] == 0x47.toByte() &&
                data[i + 188] == 0x47.toByte() &&
                data[i + 376] == 0x47.toByte()
            ) {
                return data.copyOfRange(i, data.size)
            }
            i++
        }
        return null
    }

    private fun looksLikeVideo(data: ByteArray, offset: Int): Boolean {
        val rem = data.size - offset
        if (rem <= 0) return false
        // MPEG-TS sync byte 0x47
        if (data[offset] == 0x47.toByte()) return true
        // ID3 timed metadata header before AAC/TS segment ("ID3")
        if (rem >= 3 && data[offset] == 'I'.code.toByte() &&
            data[offset + 1] == 'D'.code.toByte() &&
            data[offset + 2] == '3'.code.toByte()
        ) return true
        // HLS text playlist
        if (rem >= 4 && data[offset] == '#'.code.toByte() &&
            data[offset + 1] == 'E'.code.toByte() &&
            data[offset + 2] == 'X'.code.toByte() &&
            data[offset + 3] == 'T'.code.toByte()
        ) return true
        // ISO BMFF / fMP4 box ("ftyp", "moof", "styp", "sidx")
        if (rem >= 8) {
            val b4 = data[offset + 4]
            val b5 = data[offset + 5]
            val b6 = data[offset + 6]
            val b7 = data[offset + 7]
            val isIsoBox = (b4 == 'f'.code.toByte() && b5 == 't'.code.toByte() && b6 == 'y'.code.toByte() && b7 == 'p'.code.toByte()) ||
                (b4 == 'm'.code.toByte() && b5 == 'o'.code.toByte() && b6 == 'o'.code.toByte() && b7 == 'f'.code.toByte()) ||
                (b4 == 's'.code.toByte() && b5 == 't'.code.toByte() && b6 == 'y'.code.toByte() && b7 == 'p'.code.toByte()) ||
                (b4 == 's'.code.toByte() && b5 == 'i'.code.toByte() && b6 == 'd'.code.toByte() && b7 == 'x'.code.toByte())
            if (isIsoBox) return true
        }
        return rem >= 16
    }

    /**
     * Wrapping DataSource that transparently strips PNG disguises from media segments while
     * leaving normal streams untouched.
     */
    @OptIn(UnstableApi::class)
    class UnwrappedDataSource(private val up: DataSource) : DataSource {
        private var buf = ByteArray(0)
        private var pos = 0
        private var whole = false

        override fun open(dataSpec: DataSpec): Long {
            val length = up.open(dataSpec)
            val head = ByteArray(SIG.size)
            var got = 0
            while (got < head.size) {
                val r = up.read(head, got, head.size - got)
                if (r <= 0) break
                got += r
            }
            pos = 0
            whole = false
            buf = head.copyOf(got)
            if (!isPng(head, got)) return length

            val all = ByteArrayOutputStream(1 shl 20)
            all.write(head, 0, got)
            val chunk = ByteArray(1 shl 16)
            while (all.size() < MAX) {
                val r = up.read(chunk, 0, chunk.size)
                if (r <= 0) break
                all.write(chunk, 0, r)
            }
            val raw = all.toByteArray()
            buf = unwrap(raw) ?: raw
            whole = true
            return buf.size.toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (pos < buf.size) {
                val n = min(length, buf.size - pos)
                System.arraycopy(buf, pos, buffer, offset, n)
                pos += n
                return n
            }
            return if (whole) C.RESULT_END_OF_INPUT else up.read(buffer, offset, length)
        }

        override fun addTransferListener(transferListener: TransferListener) {
            up.addTransferListener(transferListener)
        }

        override fun getUri(): Uri? = up.uri

        override fun getResponseHeaders(): Map<String, List<String>> = up.responseHeaders

        override fun close() {
            buf = ByteArray(0)
            up.close()
        }
    }
}
