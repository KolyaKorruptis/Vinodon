package io.github.kolyakorruptis.vinodon

/** Product limits that aren't settled yet: change them here only. */
object Config {
    /** Longest total recording for one video. */
    const val MAX_TOTAL_MS = 5 * 60 * 1000L

    /** Edge length of the square output video, in pixels. */
    const val OUTPUT_SIZE = 1080
}
