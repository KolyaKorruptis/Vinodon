package io.github.kolyakorruptis.vinodon.filter

import java.io.File

/**
 * The camera filters. Snippets are recorded without them; the preview shows the filter live
 * ([PreviewFilter]) and stitching applies it to the video ([VideoFilter]), both with this [glsl].
 *
 * [glsl] defines `vec3 filtered(vec2 p)`: the colour at [p], where the visible square goes from
 * -1 to 1 with y up, the right way up however the phone is held. It reads the camera picture with
 * `vec3 source(vec2 p)`, and can use `uTime` (seconds), `luma(color)` and `random(vec2)` (0 to 1).
 * Nothing may flash fast or across the whole picture: that can trigger seizures.
 *
 * The menu shows them in this order. [id] is part of the snippets' file names, so it must never change.
 */
enum class Filter(val id: String, val label: String, val glsl: String) {
    NONE("", "None", "vec3 filtered(vec2 p) { return source(p); }"),

    VHS_GLITCH(
        "vhs", "VHS Glitch",
        """
        const float LINES = 180.0;
        // Whether a part of the picture is dragged at this moment, and how far.
        vec2 dragged(float part, float moment) {
            float on = step(0.5, random(vec2(part, moment)));
            return vec2(on, on * 0.45 * (random(vec2(moment, part)) - 0.5));
        }
        // Brightness, smeared sideways.
        float smeared(vec2 p, float width) {
            return luma(source(p)) * 0.4 + luma(source(p - vec2(width, 0.0))) * 0.3 + luma(source(p + vec2(width, 0.0))) * 0.3;
        }
        vec3 filtered(vec2 p) {
            float line = floor((p.y + 1.0) * 0.5 * LINES);
            float tick = floor(uTime * 15.0);

            // The tape never runs quite straight.
            float shift = 0.004 * sin(p.y * 9.0 + uTime * 2.3) + 0.004 * (random(vec2(line, tick)) - 0.5);

            // Every 5 seconds, a band of bad tracking runs up the picture: each time at another
            // moment and with another height, unsteady, with a ragged edge.
            float pass = floor(uTime / 5.0);
            float start = 0.3 + 1.7 * random(vec2(pass, 11.0));
            float bandY = (mod(uTime, 5.0) - start) * 1.1 - 1.3 + 0.05 * sin(uTime * 11.0);
            float height = 0.07 + 0.10 * random(vec2(pass, 13.0));
            float ragged = 0.08 * (random(vec2(line, tick + 3.0)) - 0.5);
            float band = 1.0 - smoothstep(height * 0.3, height, abs(p.y - bandY + ragged));
            shift += band * (0.05 + 0.10 * (random(vec2(line, tick + 7.0)) - 0.5));

            // About twice a second, parts of the picture are dragged sideways for a moment. They
            // ease in and out, and bend into each other over several frayed lines, without cuts.
            float moment = floor(uTime * 5.0);
            float during = fract(uTime * 5.0);
            float glitch = step(0.6, random(vec2(moment, 3.0)))
                * smoothstep(0.0, 0.3, during) * (1.0 - smoothstep(0.65, 1.0, during));
            float part = (p.y + 1.0) * 5.0 + 2.0 * random(vec2(moment, 5.0)) + 0.3 * (random(vec2(line, tick + 29.0)) - 0.5);
            vec2 drag = mix(dragged(floor(part), moment), dragged(floor(part) + 1.0, moment), smoothstep(0.35, 1.0, fract(part)));
            float jump = glitch * drag.x;
            shift += glitch * drag.y;

            // The lowest lines are torn, where the video heads switch.
            float torn = 1.0 - smoothstep(-0.97, -0.93, p.y);
            shift += torn * (0.12 + 0.08 * random(vec2(line, tick)));

            // Brightness is a little soft; colour is much softer and lags behind.
            vec2 q = vec2(p.x + shift, p.y);
            float y = smeared(q, 0.006 + 0.012 * jump);
            vec3 chroma = vec3(0.0);
            for (int i = 0; i < 6; i++) {
                vec3 c = source(q - vec2(0.012 * float(i) + 0.02 * jump, 0.0));
                chroma += (c - luma(c)) / 6.0;
            }
            // Red and blue drift apart.
            float left = smeared(q - vec2(0.026 + 0.05 * jump, 0.0), 0.006 + 0.022 * jump);
            float right = smeared(q + vec2(0.026 + 0.05 * jump, 0.0), 0.006 + 0.022 * jump);
            vec3 color = vec3(mix(y, left, 0.8), y, mix(y, right, 0.8)) + chroma * 1.4;

            // Dropouts, only in the bad band and the torn lines: thin streaks of different length
            // with a bright start and a fading tail. And fine noise everywhere.
            float along = p.x * (1.0 + 3.0 * random(vec2(line, tick + 17.0))) + 9.0 * random(vec2(line, tick));
            float streak = step(0.62, random(vec2(line + 31.0 * floor(along), tick))) * pow(1.0 - fract(along), 4.0);
            color += max(band, 0.8 * torn) * (0.75 * streak + 0.10 * (random(vec2(line, tick + 23.0)) - 0.4));
            color += 0.09 * (random(floor(p * 270.0) + tick) - 0.5);

            // Scan lines, washed-out blacks, darker corners.
            color *= 0.93 + 0.07 * cos((p.y + 1.0) * 0.5 * LINES * 6.28318);
            color = 0.06 + color * 0.92;
            return clamp(color * (1.0 - 0.12 * dot(p, p)), 0.0, 1.0);
        }
        """,
    ),

    PSYCHEDELIC(
        "psychedelic", "Psychedelic Colors",
        """
        vec3 filtered(vec2 p) {
            // The picture sways like under water, and the colours wander slowly through it.
            vec2 q = p + 0.03 * vec2(sin(p.y * 4.0 + uTime * 1.3), sin(p.x * 4.0 + uTime * 1.1));
            vec3 color = source(q);
            float light = luma(color);
            float phase = light * 1.7 + 0.25 * length(p) - uTime * 0.16;
            vec3 rainbow = 0.5 + 0.5 * cos(6.28318 * (phase + vec3(0.0, 0.33, 0.67)));
            // The picture's own brightness stays, so it remains recognizable.
            vec3 wild = rainbow * (0.25 + 1.1 * light);
            return clamp(mix(color, wild, 0.8), 0.0, 1.0);
        }
        """,
    ),

    PIXEL(
        "pixel", "Pixel",
        """
        const float CELLS = 72.0;
        float bayer2(vec2 a) { a = floor(a); return fract(a.x / 2.0 + a.y * a.y * 0.75); }
        vec3 filtered(vec2 p) {
            vec2 cell = floor((p + 1.0) * 0.5 * CELLS);
            vec3 color = vec3(0.0);
            for (int i = 0; i < 16; i++) {
                vec2 inside = (vec2(mod(float(i), 4.0), floor(float(i) / 4.0)) + 0.5) / 4.0;
                color += source((cell + inside) / CELLS * 2.0 - 1.0) / 16.0;
            }
            // Few steps of brightness, mixed by a dot pattern like on old consoles. The hue gets
            // steps of its own without dots, so grey stays grey.
            float bright = max(color.r, max(color.g, color.b));
            vec3 hue = color / max(bright, 0.001);
            hue = mix(vec3(1.0), pow(hue, vec3(1.6)), smoothstep(0.05, 0.2, bright));
            hue = floor(hue * 4.0 + 0.5) / 4.0;
            float dots = bayer2(cell * 0.5) * 0.25 + bayer2(cell);
            bright = floor(pow(bright, 0.85) * 7.0 + 0.5 + 0.7 * (dots - 0.47)) / 7.0;
            return clamp(hue * bright, 0.0, 1.0);
        }
        """,
    ),

    BLACK_AND_WHITE(
        "bw", "Black and White",
        """
        vec3 filtered(vec2 p) {
            float grey = luma(source(p));
            // A little more contrast than a plain conversion, which looks flat.
            return vec3(mix(grey, smoothstep(0.0, 1.0, grey), 0.5));
        }
        """,
    ),

    MIRROR("mirror", "Mirror", "vec3 filtered(vec2 p) { return source(vec2(-abs(p.x), p.y)); }"),

    FISH_EYE(
        "fisheye", "Fish Eye",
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
