package io.github.kolyakorruptis.vinodon.stitch

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.util.Log
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import io.github.kolyakorruptis.vinodon.filter.squareScale
import java.io.File

/**
 * Shows the centre squares of [pictures] one after the other, each for [pictureUs], instead of what
 * comes in. One piece of video for all of them plays more evenly than a piece for each.
 * [startUs] is where in the video the first one comes.
 */
class PictureShow(
    private val pictures: List<File>,
    private val pictureUs: Long,
    private val startUs: Long,
    private val size: Int,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    private inner class Program(useHdr: Boolean) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {
        private val program = gl {
            GlProgram(VERTEX, FRAGMENT).apply {
                setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            }
        }
        private var shown = -1
        private var texture = 0

        override fun configure(inputWidth: Int, inputHeight: Int) = Size(size, size)

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) = gl(presentationTimeUs) {
            // A little early, because [startUs] is only exact to some milliseconds.
            val index = ((presentationTimeUs - startUs + 10_000) / pictureUs).toInt().coerceIn(pictures.indices)
            program.use()
            if (index != shown) load(index)
            program.setSamplerTexIdUniform("uPicture", texture, 0)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        }

        private fun load(index: Int) {
            shown = index
            val bitmap = BitmapFactory.decodeFile(pictures[index].path)
            if (bitmap == null) { // Undone this very moment: the one before stays.
                Log.w("PictureShow", "Can't read ${pictures[index].name}")
                return
            }
            if (texture != 0) GlUtil.deleteTexture(texture)
            texture = GlUtil.createTexture(bitmap)
            program.setFloatsUniform("uScale", squareScale(bitmap.width, bitmap.height))
            bitmap.recycle()
        }

        override fun release() {
            super.release()
            gl {
                if (texture != 0) GlUtil.deleteTexture(texture)
                program.delete()
            }
        }
    }

    private fun <T> gl(timeUs: Long = 0, block: () -> T): T = try {
        block()
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e, timeUs)
    }

    private companion object {
        // Bitmaps start with the top row.
        const val VERTEX = """
            attribute vec4 aPosition;
            uniform vec2 uScale;
            varying vec2 vPicture;
            void main() {
                gl_Position = aPosition;
                vPicture = 0.5 + 0.5 * aPosition.xy * uScale * vec2(1.0, -1.0);
            }
        """
        const val FRAGMENT = """
            precision highp float;
            uniform sampler2D uPicture;
            varying vec2 vPicture;
            void main() { gl_FragColor = vec4(texture2D(uPicture, vPicture).rgb, 1.0); }
        """
    }
}
