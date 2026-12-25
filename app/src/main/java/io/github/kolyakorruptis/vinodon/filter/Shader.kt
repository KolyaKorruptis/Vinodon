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
 * The fragment shader around [Filter.glsl]. [external] is for the camera's frames, which need their
 * own sampler type and a matrix; otherwise the input is an ordinary texture.
 * uOut and uIn scale the centre square to the whole output and input frame.
 */
internal fun fragmentShader(filter: Filter, external: Boolean): String {
    val header = if (external) "#extension GL_OES_EGL_image_external : require\n" else ""
    val sampler = if (external) "samplerExternalOES" else "sampler2D"
    val matrix = if (external) "uniform mat4 uMatrix;" else ""
    val coordinate = if (external) "(uMatrix * vec4(uv, 0.0, 1.0)).xy" else "uv"
    return header + """
precision highp float;
uniform $sampler uTexture;
$matrix
uniform vec2 uOut;
uniform vec2 uIn;
varying vec2 vPosition;
vec3 source(vec2 p) {
    vec2 uv = clamp(p * uIn * 0.5 + 0.5, 0.0, 1.0);
    return texture2D(uTexture, $coordinate).rgb;
}
${filter.glsl.trimIndent()}
void main() {
    gl_FragColor = vec4(filtered(vPosition / uOut), 1.0);
}
"""
}

internal fun filterProgram(filter: Filter, external: Boolean) =
    GlProgram(VERTEX_SHADER, fragmentShader(filter, external)).apply {
        setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
    }

/** The centre square's share of a frame's width and height. */
internal fun squareScale(width: Int, height: Int): FloatArray {
    val side = minOf(width, height).toFloat()
    return floatArrayOf(side / width, side / height)
}
