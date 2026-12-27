package io.github.kolyakorruptis.vinodon.filter

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** Applies [filter] while stitching: takes the frame's centre square and puts out [size] x [size] pixels. */
class VideoFilter(private val filter: Filter, private val size: Int, private val staticAfterUs: Long? = null) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    private inner class Program(useHdr: Boolean) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {
        private val program = try {
            filterProgram(filter, fromCamera = false, toPreview = false)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }

        private var firstFrameUs: Long? = null
        private var staticFrames = 0

        /** The first static frame still shows some of the picture. */
        private fun staticAt(timeUs: Long): Float {
            val first = firstFrameUs ?: timeUs.also { firstFrameUs = it }
            if (staticAfterUs == null || timeUs - first < staticAfterUs) return 0f
            return if (staticFrames++ == 0) 0.6f else 1f
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            program.setFloatsUniform("uIn", squareScale(inputWidth, inputHeight))
            program.setFloatsUniform("uOut", floatArrayOf(1f, 1f))
            return Size(size, size)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                program.use()
                program.setSamplerTexIdUniform("uTexture", inputTexId, 0)
                program.setFloatsUniformIfPresent("uTime", floatArrayOf(presentationTimeUs / 1e6f))
                program.setFloatsUniformIfPresent("uStatic", floatArrayOf(staticAt(presentationTimeUs)))
                program.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                program.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }
}
