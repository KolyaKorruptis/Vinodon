package io.github.kolyakorruptis.vinodon.filter

import java.io.File

/**
 * The camera filters. Snippets are recorded without them; the preview shows the filter live
 * ([PreviewFilter]) and stitching applies it to the video ([VideoFilter]), both with this [glsl].
 *
 * [glsl] defines `vec3 filtered(vec2 p)`: the colour at [p], where the visible square goes from
 * -1 to 1 with y up. It reads the camera picture with `vec3 source(vec2 p)`.
 *
 * [id] is part of the snippets' file names, so it must never change.
 */
enum class Filter(val id: String, val label: String, val glsl: String) {
    NONE("", "None", "vec3 filtered(vec2 p) { return source(p); }"),

    BLACK_AND_WHITE(
        "bw", "Black and White",
        """
        vec3 filtered(vec2 p) {
            float grey = dot(source(p), vec3(0.299, 0.587, 0.114));
            // A little more contrast than a plain conversion, which looks flat.
            return vec3(mix(grey, smoothstep(0.0, 1.0, grey), 0.5));
        }
        """,
    ),

    FISH_EYE(
        "fisheye", "Fish eye",
        """
        vec3 filtered(vec2 p) {
            const float ANGLE = 1.12; // half the angle of view, in radians
            float r = length(p);
            if (r >= 1.0) return vec3(0.0);
            float bent = tan(r * ANGLE) / tan(ANGLE);
            vec3 color = source(p * (r > 0.001 ? bent / r : ANGLE / tan(ANGLE)));
            // Darker towards the rim of the lens, then a soft edge.
            return color * (1.0 - 0.45 * pow(r, 6.0)) * (1.0 - smoothstep(0.975, 1.0, r));
        }
        """,
    );

    /** Name for a new snippet: sorts by time, and remembers its filter. */
    fun snippetName(timeMs: Long) = "snippet-$timeMs" + (if (this == NONE) "" else "-$id") + ".mp4"

    companion object {
        /** The filter a snippet was recorded with; unknown ones (from a newer version) count as none. */
        fun of(snippet: File): Filter {
            val id = snippet.nameWithoutExtension.split("-").getOrNull(2) ?: return NONE
            return entries.firstOrNull { it.id == id } ?: NONE
        }
    }
}
