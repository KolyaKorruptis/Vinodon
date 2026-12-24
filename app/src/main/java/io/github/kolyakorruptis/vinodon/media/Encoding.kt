package io.github.kolyakorruptis.vinodon.media

import android.content.Context
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.metrics.LogSessionId
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.transformer.Codec
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings

/**
 * H.264 High at [bitrate], always re-encoding, and always in standard (limited) colour range:
 * the camera records full range, and Mastodon only passes limited-range H.264 through without
 * converting it again.
 */
fun videoEncoderFactory(context: Context, bitrate: Int): Codec.EncoderFactory {
    val delegate = DefaultEncoderFactory.Builder(context)
        .setRequestedVideoEncoderSettings(
            VideoEncoderSettings.Builder()
                .setBitrate(bitrate)
                .setEncodingProfileLevel(CodecProfileLevel.AVCProfileHigh, CodecProfileLevel.AVCLevel41)
                .build()
        )
        .setEnableFallback(true)
        .build()
    return LimitedRangeEncoderFactory(delegate)
}

private class LimitedRangeEncoderFactory(private val delegate: Codec.EncoderFactory) : Codec.EncoderFactory by delegate {
    override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec =
        delegate.createForVideoEncoding(format.buildUpon().setColorInfo(ColorInfo.SDR_BT709_LIMITED).build(), logSessionId)

    // Re-encode even when the input could be copied, so bitrate and colour range always apply.
    override fun videoNeedsEncoding(): Boolean = true
}
