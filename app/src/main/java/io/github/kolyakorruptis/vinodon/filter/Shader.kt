package io.github.kolyakorruptis.vinodon.filter

import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil

internal const val VERTEX_SHADER = """
attribute vec4 aPosition;
varying vec2 vPosition;
void main() {
    gl_Position = aPosition;
    vPosition = aPosition.xy;
}
"""

/**
 * The fragment shader around [Filter.glsl]. [fromCamera] is for the camera's frames, which need
 * their own sampler type and a matrix; otherwise the input is an ordinary, upright texture.
 * [toPreview] is for drawing on the screen; otherwise the output is upright.
 * uOut and uIn scale the centre square to the whole output and input frame. The preview stays
 * portrait and mirrors selfies, the recording doesn't: uUp is the direction on the screen that is
 * up in the recording, and uSide is -1 for a mirrored preview, so both look the same.
 */
internal fun fragmentShader(filter: Filter, fromCamera: Boolean, toPreview: Boolean): String {
    val header = if (fromCamera) "#extension GL_OES_EGL_image_external : require\n" else ""
    val sampler = if (fromCamera) "samplerExternalOES" else "sampler2D"
    val matrix = if (fromCamera) "uniform mat4 uMatrix;" else ""
    // In the preview: from the upright square to the one on the screen, and back.
    val toScreen = if (fromCamera) "p.x *= uSide; p = vec2(p.x * uUp.y + p.y * uUp.x, p.y * uUp.y - p.x * uUp.x);" else ""
    val toUpright = if (toPreview) "p = vec2((p.x * uUp.y - p.y * uUp.x) * uSide, dot(p, uUp));" else ""
    val coordinate = if (fromCamera) "(uMatrix * vec4(uv, 0.0, 1.0)).xy" else "uv"
    return header + """
precision highp float;
uniform $sampler uTexture;
$matrix
uniform vec2 uOut;
uniform vec2 uIn;
uniform float uTime;
uniform float uStatic;
${if (fromCamera || toPreview) "uniform vec2 uUp;\nuniform float uSide;" else ""}
varying vec2 vPosition;
float luma(vec3 color) { return dot(color, vec3(0.299, 0.587, 0.114)); }
float random(vec2 seed) {
    seed = fract(seed * vec2(0.1031, 0.1137));
    seed += dot(seed, seed.yx + 33.33);
    return fract((seed.x + seed.y) * seed.x * 7.13);
}
// The snow of an empty channel: fine, smeared sideways, new in every frame, and about as
// bright as an ordinary picture, so that it doesn't flash.
float tvStatic(vec2 p) {
    float seed = fract(uTime) * 977.0;
    float row = floor((p.y + 1.0) * 0.5 * 300.0);
    float along = p.x * 120.0 + 60.0 * random(vec2(row, seed));
    float snow = mix(random(vec2(floor(along), row + seed)), random(vec2(floor(along) + 1.0, row + seed)), smoothstep(0.0, 1.0, fract(along)));
    return smoothstep(0.15, 1.0, snow) * (0.85 + 0.25 * sin(p.y * 3.0 + seed));
}
vec3 source(vec2 p) {
    $toScreen
    vec2 uv = clamp(p * uIn * 0.5 + 0.5, 0.0, 1.0);
    return texture2D(uTexture, $coordinate).rgb;
}
${filter.glsl.trimIndent()}
void main() {
    vec2 p = vPosition / uOut;
    $toUpright
    gl_FragColor = vec4(filtered(p), 1.0);
}
"""
}

internal fun filterProgram(filter: Filter, fromCamera: Boolean, toPreview: Boolean) =
    GlProgram(VERTEX_SHADER, fragmentShader(filter, fromCamera, toPreview)).apply {
        setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
    }

/** The centre square's share of a frame's width and height. */
internal fun squareScale(width: Int, height: Int): FloatArray {
    val side = minOf(width, height).toFloat()
    return floatArrayOf(side / width, side / height)
}

/**
 * The matrix for the camera's frames in the preview: from the square on the screen (0 to 1, from the
 * bottom left) to the middle square of the frame's crop rectangle, in a [width] x [height] frame
 * (0 to 1, from the top left). The frame has to be turned clockwise by [rotationDegrees] and then
 * mirrored if [mirrored], see CameraX's SurfaceRequest.TransformationInfo.
 */
internal fun screenToFrame(
    width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int, rotationDegrees: Int, mirrored: Boolean,
): FloatArray {
    val side = minOf(right - left, bottom - top).toFloat()
    val (cos, sin) = when (rotationDegrees) {
        90 -> 0f to 1f
        180 -> -1f to 0f
        270 -> 0f to -1f
        else -> 1f to 0f
    }
    val flip = if (mirrored) -1f else 1f
    // How far to go in the frame for a step to the right and a step up on the screen.
    val rightX = flip * cos * side / width
    val rightY = -flip * sin * side / height
    val upX = -sin * side / width
    val upY = -cos * side / height
    val middleX = (left + right) / 2f / width
    val middleY = (top + bottom) / 2f / height
    return floatArrayOf(
        rightX, rightY, 0f, 0f,
        upX, upY, 0f, 0f,
        0f, 0f, 1f, 0f,
        middleX - (rightX + upX) / 2, middleY - (rightY + upY) / 2, 0f, 1f,
    )
}
