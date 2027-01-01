package io.github.kolyakorruptis.vinodon.filter

import java.io.File
import kotlin.math.roundToInt

/**
 * The camera filters. Snippets are recorded without them; the preview shows the filter live
 * ([PreviewFilter]) and stitching applies it to the video ([VideoFilter]), both with this [glsl].
 *
 * [glsl] defines `vec3 filtered(vec2 p)`: the colour at [p], where the visible square goes from
 * -1 to 1 with y up, the right way up however the phone is held. It reads the camera picture with
 * `vec3 source(vec2 p)`, and can use `uTime` (seconds), `luma(color)`, `random(vec2)` (0 to 1) and
 * `tvStatic(vec2)` (0 to 1).
 * `uStatic` is how much TV static covers the picture (0 to 1): only the last frames of a snippet
 * have it, and only with [endsInStatic].
 * Up to [MAX_ACTIVE] filters can be on together: the later one then gets the earlier one's
 * finished picture as its `source`.
 * Nothing may flash fast or across the whole picture: that can trigger seizures.
 *
 * The menu shows them in this order. [id] is part of the snippets' file names, so it must never change.
 */
enum class Filter(val id: String, val label: String, val glsl: String, val endsInStatic: Boolean = false) {
    VHS_GLITCH(
        "vhs", "VHS Glitch",
        """
        const float LINES = 180.0;
        // Whether a part of the picture is dragged at this moment, and how far.
        vec2 dragged(float part, float moment) {
            float on = step(0.5, random(vec2(part, moment)));
            return vec2(on, on * 0.28 * (random(vec2(moment, part)) - 0.5));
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
            float height = 0.097 + 0.030 * random(vec2(pass, 13.0));
            float ragged = 0.05 * (random(vec2(line, tick + 3.0)) - 0.5);
            float band = 1.0 - smoothstep(0.0, height * 1.3, abs(p.y - bandY + ragged));
            shift += band * (0.05 + 0.10 * (random(vec2(line, tick + 7.0)) - 0.5));

            // About twice a second, parts of the picture are dragged sideways for a moment. They
            // ease in and out, and bend into each other over several frayed lines, without cuts.
            float moment = floor(uTime * 5.0);
            float during = fract(uTime * 5.0);
            float glitch = step(0.6, random(vec2(moment, 3.0)))
                * smoothstep(0.0, 0.3, during) * (1.0 - smoothstep(0.65, 1.0, during));
            float part = (p.y + 1.0) * 5.0 + 2.0 * random(vec2(moment, 5.0)) + 0.3 * (random(vec2(line, tick + 29.0)) - 0.5);
            vec2 drag = mix(dragged(floor(part), moment), dragged(floor(part) + 1.0, moment), smoothstep(0.35, 1.0, fract(part)));
            float jump = glitch * drag.x * (1.0 - band);
            shift += glitch * drag.y * (1.0 - band);

            // The lowest lines are torn, where the video heads switch.
            float torn = 1.0 - smoothstep(-0.97, -0.93, p.y);
            shift += torn * (0.12 + 0.08 * random(vec2(line, tick)));

            // Changing the channel: the picture tears before the static takes over.
            shift += uStatic * 0.5 * (random(vec2(line, tick + 43.0)) - 0.5);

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

            // Dropouts, only in the bad band and the torn lines: faint streaks that swell and fade,
            // soft on all sides, in snow that is smeared sideways. And fine noise everywhere.
            float across = 0.5 - 0.5 * cos((p.y + 1.0) * 0.5 * LINES * 6.28318);
            float along = p.x * (1.0 + 2.0 * random(vec2(line, tick + 17.0))) + 9.0 * random(vec2(line, tick));
            float chance = random(vec2(line + 31.0 * floor(along), tick));
            float inside = fract(along);
            float streak = smoothstep(0.55, 1.0, chance) * smoothstep(0.0, 0.25, inside) * pow(1.0 - inside, 2.0) * 2.0;
            float grain = p.x * (9.0 + 14.0 * random(vec2(line, tick + 41.0))) + 50.0 * random(vec2(line, tick + 23.0));
            float snow = mix(random(vec2(floor(grain), line + tick)), random(vec2(floor(grain) + 1.0, line + tick)), smoothstep(0.0, 1.0, fract(grain)));
            color += max(band, 0.8 * torn) * (0.45 * streak * across + 0.30 * (snow - 0.42) * (0.25 + 0.75 * across));
            color += 0.09 * (random(floor(p * 270.0) + tick) - 0.5);

            // Scan lines, washed-out blacks, darker corners.
            color *= 0.93 + 0.07 * cos((p.y + 1.0) * 0.5 * LINES * 6.28318);
            color = 0.06 + color * 0.92;
            if (uStatic > 0.0) color = mix(color, vec3(tvStatic(p)), uStatic);
            return clamp(color * (1.0 - 0.12 * dot(p, p)), 0.0, 1.0);
        }
        """,
        endsInStatic = true,
    ),

    SUNBURN(
        "sunburn", "Sunburn",
        """
        vec3 filtered(vec2 p) {
            // Like slide film in the wrong chemicals: hard contrast, burnt-out yellow highlights,
            // green in the middle and blue-green shadows.
            vec3 c = source(p);
            c = mix(vec3(luma(c)), c, 1.5);
            c = smoothstep(0.0, 1.0, clamp(c * 1.12, 0.0, 1.0));
            c = vec3(smoothstep(0.08, 0.80, c.r), pow(c.g, 0.72), 0.24 + 0.42 * c.b);
            float light = luma(c);
            c = mix(vec3(light), c, 1.45) + vec3(-0.05, 0.05, 0.02) * (1.0 - light);
            c += 0.07 * (random(floor(p * 300.0) + floor(uTime * 15.0)) - 0.5);
            return clamp(c * 1.08, 0.0, 1.0);
        }
        """,
    ),

    TV_WALL(
        "tvwall", "TV Wall",
        """
        // Where the camera turns, in sets: around a middle that wanders far over the wall.
        vec2 corner(float n) {
            float turn = n * 1.9 + 0.5 * random(vec2(n, 31.0));
            return 4.0 * vec2(cos(n * 0.12), sin(n * 0.12)) + (1.35 + 0.35 * random(vec2(n, 37.0))) * vec2(cos(turn), sin(turn));
        }
        // By turns far away (up to 5 sets side by side) and close (2 sets).
        float zoomed(float n) { return (mod(n, 2.0) * 2.0 - 1.0) * (0.3 + 0.4 * random(vec2(n, 41.0))); }
        vec3 filtered(vec2 p) {
            // The camera roams a huge wall: straight, then a sharp turn every 2.4 seconds. Every
            // 2.7 seconds it quickly zooms in or out, and holds.
            float leg = uTime / 2.4;
            vec2 pan = mix(corner(floor(leg)), corner(floor(leg) + 1.0), fract(leg));
            float hold = uTime / 2.7 + 0.5;
            float zoom = exp2(mix(zoomed(floor(hold)), zoomed(floor(hold) + 1.0), smoothstep(0.62, 1.0, fract(hold))));
            vec2 middle = 1.5 + pan;
            vec2 grid = p * 1.5 * zoom + middle;
            vec2 cell = floor(grid);
            vec2 q = (fract(grid) - 0.5) * 2.0;
            vec2 bent = q * (1.0 + 0.05 * dot(q.yx, q.yx)) * 1.06;
            float edge = (1.0 - smoothstep(0.95, 1.0, abs(bent.x))) * (1.0 - smoothstep(0.95, 1.0, abs(bent.y)));
            float n = cell.x + 7.0 * cell.y + 40.0;
            // Most sets share one big picture; a few show all of it, and that changes every 2 seconds.
            float own = step(0.7, random(vec2(n + 1.0, floor(uTime * 0.5 + n * 0.21))));
            // The big picture stays in place behind the sets, and comes a little closer when zooming in.
            vec2 shared = (cell + 0.5 + 0.5 * bent - middle) / (1.5 * zoom) * min(1.0, mix(1.0, zoom, 0.6));
            vec3 c = source(mix(shared, bent, own));
            // Now and then a set has no signal for half a second.
            float slot = uTime / 1.2 + n * 0.37;
            float dead = step(0.94, random(vec2(n + 5.0, floor(slot)))) * step(fract(slot) * 1.2, 0.5);
            if (dead > 0.0) c = vec3(0.8 * tvStatic(bent * 0.45 + n));
            float tone = random(vec2(n + 3.0, 8.0));
            c = mix(c, c * mix(vec3(0.75, 0.95, 1.25), vec3(1.25, 0.95, 0.75), tone), 0.6) * 1.12;
            c *= 0.88 + 0.12 * cos(6.28318 * (q.y + 1.0) * 32.0);
            return clamp(c * edge * (1.0 - 0.18 * dot(q, q)) + 0.025, 0.0, 1.0);
        }
        """,
    ),

    CUT_UP(
        "cutup", "Cut-Up",
        """
        vec2 swung(vec2 p, float a) { return vec2(cos(a) * p.x - sin(a) * p.y, sin(a) * p.x + cos(a) * p.y); }
        // Beyond the edge, the picture starts again, mirrored.
        vec2 folded(vec2 p) { return 1.0 - abs(mod(p + 1.0, 4.0) - 2.0); }
        vec3 filtered(vec2 p) {
            // Every 2.6 seconds the picture is cut into other strips, which keep sliding apart until
            // the next cut. By turns rows, columns and diagonals (from bottom left to top right).
            float cut = floor(uTime / 2.6), part = fract(uTime / 2.6);
            float creep = 0.6 + 0.6 * part;
            float kind = mod(cut, 3.0);
            float a = kind < 1.0 ? 0.0 : kind < 2.0 ? 1.5708 : -0.6;
            // 4 to 8 strips of different widths.
            float count = 4.0 + floor(5.0 * random(vec2(cut, 29.0)));
            vec2 q = swung(p, a);
            float y = (q.y + 1.0) * 0.5 * count;
            y += 0.30 * sin(y * 2.4 + cut * 1.7);
            float piece = floor(y);
            float line = min(fract(y), 1.0 - fract(y)) / count * 2.0;
            float n = random(vec2(piece + 12.0, cut + 13.0));
            q.x += (mod(piece, 2.0) * 2.0 - 1.0) * (0.15 + 0.55 * n) * creep;
            // Some show the picture close up.
            if (random(vec2(piece + 31.0, cut)) > 0.65) q *= 0.55;
            q = swung(q, -a);
            vec3 c = source(folded(q));
            // Some pieces are printed in one loud colour.
            float ink = step(0.62, random(vec2(piece + 7.0, cut + 3.0)));
            float which = floor(5.0 * random(vec2(cut + 1.0, piece + 50.0)));
            vec3 paper = which < 1.0 ? vec3(1.0, 0.85, 0.10) : which < 2.0 ? vec3(1.0, 0.30, 0.42)
                : which < 3.0 ? vec3(0.25, 0.85, 0.95) : which < 4.0 ? vec3(0.55, 0.95, 0.30) : vec3(0.96, 0.94, 0.88);
            c = mix(c, mix(vec3(0.06, 0.05, 0.10), paper, smoothstep(0.12, 0.80, luma(c))), ink);
            return clamp(c * smoothstep(0.004, 0.012, line), 0.0, 1.0);
        }
        """,
    ),

    KALEIDOSCOPE(
        "kaleidoscope", "Kaleidoscope",
        """
        vec2 swung(vec2 p, float a) { return vec2(cos(a) * p.x - sin(a) * p.y, sin(a) * p.x + cos(a) * p.y); }
        vec3 filtered(vec2 p) {
            // Three mirrors in a triangle; whatever is outside is folded back in until it is inside.
            vec2 q = swung(p, uTime * 0.10);
            float bounces = 0.0;
            for (int i = 0; i < 5; i++) {
                for (int k = 0; k < 3; k++) {
                    float a = 1.5708 + 2.0944 * float(k);
                    vec2 mirror = vec2(cos(a), sin(a));
                    float beyond = dot(q, mirror) - 0.27;
                    if (beyond > 0.0) { q -= 2.0 * beyond * mirror; bounces += 1.0; }
                }
            }
            // The tube turns over the picture, so that the pattern keeps changing.
            vec2 at = swung(q * 1.25, uTime * 0.23) + 0.28 * vec2(sin(uTime * 0.37), cos(uTime * 0.29));
            return clamp(source(at) * 1.1 * pow(0.955, bounces), 0.0, 1.0);
        }
        """,
    ),

    DISCO_BALL(
        "discoball", "Disco Ball",
        """
        vec3 filtered(vec2 p) {
            const float ROWS = 19.0;
            float r = length(p) / 0.93;
            // Behind the ball: the darkened room, with spots of light wandering over it.
            vec2 w = vec2(atan(p.x, p.y) * 5.0 + uTime * 0.5, length(p) * 5.0);
            vec2 s = fract(w) - 0.5;
            float spot = step(0.45, random(floor(w) + 3.0)) * (1.0 - smoothstep(0.10, 0.32, length(s)));
            vec3 room = source(p) * (0.13 + 0.45 * spot) + vec3(0.10, 0.09, 0.13) * spot;
            if (r >= 1.0) return room;
            vec3 n = vec3(p / 0.93, sqrt(1.0 - r * r));
            float lat = asin(n.y) / 3.14159 * ROWS;
            float row = floor(lat);
            float latMid = (row + 0.5) * 3.14159 / ROWS;
            float count = max(3.0, floor(2.0 * ROWS * cos(latMid)));
            float turn = uTime * 0.22;
            float lon = (atan(n.x, n.z) + turn) / 6.28318 * count;
            float column = floor(lon);
            vec2 q = vec2(fract(lon), fract(lat)) * 2.0 - 1.0;
            float lonMid = (column + 0.5) * 6.28318 / count - turn;
            vec3 tile = vec3(cos(latMid) * sin(lonMid), sin(latMid), cos(latMid) * cos(lonMid));
            float id = mod(column, count);
            vec2 crooked = vec2(random(vec2(id, row + 40.0)), random(vec2(row + 70.0, id))) - 0.5;
            // Every tile is a flat little mirror, glued on slightly crooked.
            vec3 c = source(tile.xy * (0.75 + 0.35 * dot(tile.xy, tile.xy)) + 0.16 * crooked + q * 0.10);
            c *= (0.45 + 0.65 * tile.z) * (0.75 + 0.5 * random(vec2(id + 9.0, row + 20.0)));
            vec3 facing = normalize(tile + 0.12 * vec3(crooked, 0.0));
            float glint = pow(max(dot(facing, normalize(vec3(-0.45, 0.55, 0.75))), 0.0), 90.0)
                + 0.8 * pow(max(dot(facing, normalize(vec3(0.6, 0.15, 0.8))), 0.0), 140.0)
                + 0.6 * pow(max(dot(facing, normalize(vec3(-0.1, -0.6, 0.8))), 0.0), 140.0);
            c += vec3(1.0, 0.97, 0.9) * glint * 0.9;
            float gap = (1.0 - smoothstep(0.82, 0.96, abs(q.x))) * (1.0 - smoothstep(0.82, 0.96, abs(q.y)));
            c *= 0.12 + 0.88 * gap;
            return clamp(mix(c, room, smoothstep(0.985, 1.0, r)), 0.0, 1.0);
        }
        """,
    ),

    PHOTOCOPY(
        "photocopy", "Photocopy",
        """
        vec3 filtered(vec2 p) {
            float tick = floor(uTime * 6.0);
            float near = 0.0, far = 0.0;
            for (int i = 0; i < 8; i++) {
                vec2 d = vec2(cos(float(i) * 0.7854), sin(float(i) * 0.7854));
                near += luma(source(p + d * 0.004)) / 8.0;
                far += luma(source(p + d * 0.07)) / 8.0;
            }
            float light = near + 1.1 * (near - far);
            light += 0.30 * (random(floor(p * 210.0) + tick) - 0.5) + 0.05 * sin(p.x * 60.0) * random(vec2(floor(p.x * 30.0), tick));
            float ink = 1.0 - smoothstep(0.36, 0.46, light);
            vec3 paper = vec3(0.98, 0.86, 0.10);
            return mix(paper, vec3(0.06, 0.05, 0.07), ink);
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

    VIGNETTE(
        "vignette", "Vignette",
        """
        vec3 filtered(vec2 p) {
            // Darker towards the corners, like an old lens.
            return source(p) * max(0.0, 1.0 - 0.42 * pow(length(p), 2.5));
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

    companion object {
        const val MAX_ACTIVE = 2

        /**
         * The active filters after a tap on [tapped], oldest first: an active one goes off, another
         * one comes on and takes the place of the oldest if there would be too many.
         */
        fun afterTap(active: List<Filter>, tapped: Filter): List<Filter> =
            if (tapped in active) active - tapped else (active + tapped).takeLast(MAX_ACTIVE)

        /** Name for a new snippet: sorts by time, and remembers its filters in their order and its [speed]. */
        fun snippetName(timeMs: Long, filters: List<Filter>, speed: Double = 1.0) =
            (listOf("snippet", "$timeMs") + filters.map { it.id } + listOfNotNull(speedName(speed)))
                .joinToString("-") + ".mp4"

        /** Two times faster is x2, half the speed s2. */
        private fun speedName(speed: Double) = when {
            speed > 1 -> "x${speed.roundToInt()}"
            speed < 1 -> "s${(1 / speed).roundToInt()}"
            else -> null
        }

        /** Name for the picture taken from a snippet; a single picture has no speed. */
        fun pictureName(snippetName: String) =
            snippetName.removeSuffix(".mp4").split("-").filterNot { SPEED.matches(it) }.joinToString("-") + ".jpg"

        /** How many times faster the snippet runs in the video than it was recorded; less than 1 for slow motion. */
        fun speedOf(snippet: File): Double {
            val (kind, times) = snippet.nameWithoutExtension.split("-").drop(2)
                .firstNotNullOfOrNull { SPEED.matchEntire(it) }?.destructured ?: return 1.0
            return if (kind == "x") times.toDouble() else 1 / times.toDouble()
        }

        private val SPEED = Regex("([xs])([1-9][0-9]?)")

        private const val CLOCK_ROUND_MS = 600_000L

        /** `uTime` for a moment given in ms of [android.os.SystemClock.elapsedRealtime]; starts again every 10 minutes. */
        fun clock(elapsedMs: Long): Float = (elapsedMs % CLOCK_ROUND_MS) / 1000f

        /** [name] with the moment of the snippet's first frame added, so that the video repeats what the preview showed. */
        fun withStart(name: String, elapsedMs: Long) =
            name.removeSuffix(".mp4") + "-t${elapsedMs % CLOCK_ROUND_MS}.mp4"

        /** The moment added by [withStart], for [clock]; null if there is none (from an older version). */
        fun startOf(snippet: File): Long? =
            snippet.nameWithoutExtension.split("-").drop(2).firstNotNullOfOrNull { START.matchEntire(it) }
                ?.groupValues?.get(1)?.toLongOrNull()

        private val START = Regex("t([0-9]+)")

        /** The filters a snippet was recorded with; unknown ones (from a newer version) are left out. */
        fun of(snippet: File): List<Filter> =
            snippet.nameWithoutExtension.split("-").drop(2).mapNotNull { id -> entries.firstOrNull { it.id == id } }
    }
}
