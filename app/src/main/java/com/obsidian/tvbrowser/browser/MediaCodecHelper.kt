package com.obsidian.tvbrowser.browser

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import java.util.Locale

data class HardwareVideoCaps(
    val hw4kAv1: Boolean,
    val hwVp9: Boolean,
    val hw4kVp9: Boolean,
    val hw4kHevc: Boolean,
    val hw4kAvc: Boolean
)

/**
 * Inspects device hardware video decoders once at startup so the WebView codec guard can reject
 * CPU software-decoded 4K AV1/VP9 streams while keeping true hardware 4K SDR decoders active.
 */
object MediaCodecHelper {

    fun detectHardwareCaps(): HardwareVideoCaps {
        return runCatching {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            var hw4kAv1 = false
            var hwVp9 = false
            var hw4kVp9 = false
            var hw4kHevc = false
            var hw4kAvc = false

            for (info in infos) {
                if (info.isEncoder) continue
                if (!isHardwareDecoder(info)) continue

                for (type in info.supportedTypes) {
                    val mime = type.lowercase(Locale.US)
                    val supports4k = runCatching {
                        info.getCapabilitiesForType(type)
                            ?.videoCapabilities
                            ?.isSizeSupported(3840, 2160) == true
                    }.getOrDefault(false)

                    when (mime) {
                        "video/av01" -> if (supports4k) hw4kAv1 = true
                        "video/x-vnd.on2.vp9" -> {
                            hwVp9 = true
                            if (supports4k) hw4kVp9 = true
                        }
                        "video/hevc" -> if (supports4k) hw4kHevc = true
                        "video/avc" -> if (supports4k) hw4kAvc = true
                    }
                }
            }

            HardwareVideoCaps(
                hw4kAv1 = hw4kAv1,
                hwVp9 = hwVp9,
                hw4kVp9 = hw4kVp9,
                hw4kHevc = hw4kHevc,
                hw4kAvc = hw4kAvc
            )
        }.getOrElse {
            HardwareVideoCaps(
                hw4kAv1 = false,
                hwVp9 = true,
                hw4kVp9 = true,
                hw4kHevc = true,
                hw4kAvc = true
            )
        }
    }

    private fun isHardwareDecoder(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated && !info.isSoftwareOnly
        }
        val lower = info.name.lowercase(Locale.US)
        return !lower.startsWith("omx.google.") &&
            !lower.startsWith("c2.android.") &&
            !lower.contains(".sw.") &&
            !lower.contains("ffmpeg")
    }

    fun shouldBlockAv1(caps: HardwareVideoCaps): Boolean = !caps.hw4kAv1

    fun shouldBlockVp9(caps: HardwareVideoCaps): Boolean = !caps.hwVp9
}
