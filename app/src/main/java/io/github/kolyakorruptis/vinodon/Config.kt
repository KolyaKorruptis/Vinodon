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

    /** How much faster snippets recorded with Fast Forward run in the video. */
    const val FAST_FORWARD = 3

    /** How long a single picture, taken with a tap, is shown in the video: 10 per second, for stop motion. */
    const val PICTURE_MS = 100L

    /** Highest video bitrate for uploads (bit/s); long videos get less to fit the server's size limit. */
    const val UPLOAD_MAX_BITRATE = 6_000_000

    /** Audio bitrate of uploads (bit/s), counted in the size budget. */
    const val UPLOAD_AUDIO_BITRATE = 128_000
}
