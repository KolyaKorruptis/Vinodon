package io.github.kolyakorruptis.vinodon

/** The choices for the longest total recording: fine steps for short videos, coarse ones for long. */
object RecordingLimit {
    val STOPS_MS: List<Long> =
        ((1..10) + listOf(12, 15, 20, 30, 45, 60, 90, 120, 180, 240, 300, 360, 420)).map { it * 1000L }

    const val DEFAULT_MS = 7_000L

    /** The slider position closest to [ms]. */
    fun indexOf(ms: Long): Int = STOPS_MS.indices.minBy { kotlin.math.abs(STOPS_MS[it] - ms) }

    /** "7 s", "1 min", "1:30 min". */
    fun label(ms: Long): String {
        val s = ms / 1000
        return when {
            s < 60 -> "$s s"
            s % 60 == 0L -> "${s / 60} min"
            else -> "${s / 60}:${(s % 60).toString().padStart(2, '0')} min"
        }
    }

    /** Recorded time next to the limit: "3.2 / 7 s", or "0:32 / 1:30" for limits from a minute up. */
    fun progressLabel(usedMs: Long, limitMs: Long): String {
        fun clock(ms: Long) = "${ms / 60_000}:${(ms / 1000 % 60).toString().padStart(2, '0')}"
        return if (limitMs < 60_000) "${usedMs / 1000}.${usedMs % 1000 / 100} / ${label(limitMs)}"
        else "${clock(usedMs)} / ${clock(limitMs)}"
    }
}
