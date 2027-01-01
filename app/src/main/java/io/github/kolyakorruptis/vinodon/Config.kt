package io.github.kolyakorruptis.vinodon

/** Product limits that aren't settled yet: change them here only. */
object Config {
    /** Edge length of the square output video, in pixels. */
    const val OUTPUT_SIZE = 1080

    /**
     * Video bitrate of the stitched video kept in the app (bit/s). Generous on purpose: the
     * upload is encoded again from it, sized to fit the instance's limit.
     */
    const val STITCH_BITRATE = 8_000_000

    /** How much faster snippets recorded with Fast Forward run in the video: one more step with each tap. */
    val FAST_FORWARD = listOf(2.0, 3.0, 4.0)

    /** The speed after a tap on a button that goes through [steps]; 1 is off, and comes after the last. */
    fun speedAfterTap(speed: Double, steps: List<Double>): Double = steps.getOrElse(steps.indexOf(speed) + 1) { 1.0 }

    /** How long a single picture, taken with a tap, is shown in the video: 10 per second, for stop motion. */
    const val PICTURE_MS = 100L

    /** Highest video bitrate for uploads (bit/s); long videos get less to fit the server's size limit. */
    const val UPLOAD_MAX_BITRATE = 6_000_000

    /** Audio bitrate of uploads (bit/s), counted in the size budget. */
    const val UPLOAD_AUDIO_BITRATE = 128_000
}
