package io.github.kolyakorruptis.vinodon.filter

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.camera.core.CameraEffect
import androidx.camera.core.SurfaceOutput
import androidx.camera.core.SurfaceProcessor
import androidx.camera.core.SurfaceRequest
import androidx.media3.common.C
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import io.github.kolyakorruptis.vinodon.BuildConfig
import java.util.concurrent.Executor

/**
 * Shows [Filter]s live in the viewfinder: CameraX sends the preview's frames through here, never
 * the recording's. [onError] is called on the filter's own thread.
 */
class PreviewFilter(private val onError: (Throwable) -> Unit) : SurfaceProcessor {

    /** Applied in this order. Can be changed at any time, but not to none; the next frame uses it. */
    @Volatile
    var filters = emptyList<Filter>()

    /** How the phone is held, as a Surface.ROTATION_* value. */
    @Volatile
    var deviceRotation = Surface.ROTATION_0

    /** Whether the preview shows a mirror image (the front camera). */
    @Volatile
    var mirrored = false

    private val thread = HandlerThread("PreviewFilter").apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { handler.post(it) }

    /** To be added to the camera's session. */
    val effect: CameraEffect = object : CameraEffect(PREVIEW, executor, this, { onError(it) }) {}

    // Everything below is used on [thread] only.
    private var display: EGLDisplay? = null
    private var context: EGLContext? = null
    private var placeholder: EGLSurface? = null
    private var programs = emptyList<GlProgram>()
    private var programFilters = emptyList<Filter>()
    private val between = mutableListOf<SquareTexture>()
    private var input: SurfaceTexture? = null
    private val outputs = mutableMapOf<SurfaceOutput, EGLSurface>()
    private val textureMatrix = FloatArray(16)
    private val outputMatrix = FloatArray(16)
    private var statsFrames = 0
    private var statsSince = 0L
    private var statsDrawMs = 0f

    override fun onInputSurface(request: SurfaceRequest) {
        try {
            setUpGl()
            val textureId = GlUtil.createExternalTexture()
            val texture = SurfaceTexture(textureId)
            texture.setDefaultBufferSize(request.resolution.width, request.resolution.height)
            val surface = Surface(texture)
            input = texture
            texture.setOnFrameAvailableListener({ if (it === input) draw(it, textureId, request) }, handler)
            request.provideSurface(surface, executor) {
                texture.setOnFrameAvailableListener(null)
                if (input === texture) input = null
                texture.release()
                surface.release()
                GlUtil.deleteTexture(textureId)
            }
        } catch (e: Exception) {
            request.willNotProvideSurface()
            onError(e)
        }
    }

    override fun onOutputSurface(output: SurfaceOutput) {
        try {
            setUpGl()
            val surface = output.getSurface(executor) { removeOutput(output) }
            outputs[output] = GlUtil.createEglSurface(display!!, surface, C.COLOR_TRANSFER_SDR, false)
        } catch (e: Exception) {
            output.close()
            onError(e)
        }
    }

    private fun removeOutput(output: SurfaceOutput) {
        outputs.remove(output)?.let {
            GlUtil.focusEglSurface(display!!, context!!, placeholder!!, 1, 1)
            GlUtil.destroyEglSurface(display, it)
        }
        output.close()
    }

    private fun setUpGl() {
        if (context != null) return
        val d = GlUtil.getDefaultEglDisplay()
        val c = GlUtil.createEglContext(d)
        placeholder = GlUtil.createFocusedPlaceholderEglSurface(c, d)
        display = d
        context = c
    }

    private fun draw(texture: SurfaceTexture, textureId: Int, request: SurfaceRequest) {
        val started = SystemClock.elapsedRealtimeNanos()
        try {
            texture.updateTexImage()
            texture.getTransformMatrix(textureMatrix)
            val programs = programsFor(filters)
            if (programs.isEmpty()) return
            for ((output, eglSurface) in outputs) {
                val size = output.size
                GlUtil.focusEglSurface(display!!, context!!, eglSurface, size.width, size.height)
                val steps = texturesBetween(programs.size - 1, minOf(size.width, size.height))
                output.updateTransformMatrix(outputMatrix, textureMatrix)
                val square = squareScale(size.width, size.height)
                programs.forEachIndexed { i, program ->
                    val target = steps.getOrNull(i)
                    if (target != null) {
                        GlUtil.focusFramebufferUsingCurrentContext(target.framebuffer, target.size, target.size)
                    } else if (i > 0) {
                        GlUtil.focusEglSurface(display!!, context!!, eglSurface, size.width, size.height)
                    }
                    program.use()
                    program.setSamplerTexIdUniform("uTexture", if (i == 0) textureId else steps[i - 1].texture, 0)
                    program.setFloatsUniformIfPresent("uMatrix", outputMatrix)
                    program.setFloatsUniform("uIn", if (i == 0) square else WHOLE)
                    program.setFloatsUniform("uOut", if (target == null) square else WHOLE)
                    program.setFloatsUniformIfPresent("uUp", upOnScreen(deviceRotation))
                    program.setFloatsUniformIfPresent("uSide", floatArrayOf(if (mirrored) -1f else 1f))
                    program.setFloatsUniformIfPresent("uTime", floatArrayOf((started / 1_000_000 % 600_000) / 1000f))
                    program.bindAttributesAndUniforms()
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                    GlUtil.checkGlError()
                }
                EGLExt.eglPresentationTimeANDROID(display, eglSurface, texture.timestamp)
                EGL14.eglSwapBuffers(display, eglSurface)
            }
        } catch (e: Exception) {
            input = null
            onError(e)
            return
        }
        if (BuildConfig.DEBUG) logStats(started, request)
    }

    /** One program per filter: the first reads the camera, the last draws on the screen. */
    private fun programsFor(filters: List<Filter>): List<GlProgram> {
        if (programFilters == filters) return programs
        programs.forEach { it.delete() }
        programs = emptyList()
        programFilters = emptyList()
        programs = filters.mapIndexed { i, filter ->
            filterProgram(filter, fromCamera = i == 0, toPreview = i == filters.lastIndex)
        }
        programFilters = filters
        return programs
    }

    /** What one filter hands to the next: an upright square picture. */
    private class SquareTexture(val size: Int) {
        val texture = GlUtil.createTexture(size, size, /* useHighPrecisionColorComponents= */ false)
        val framebuffer = GlUtil.createFboForTexture(texture)

        fun delete() {
            GlUtil.deleteFbo(framebuffer)
            GlUtil.deleteTexture(texture)
        }
    }

    private fun texturesBetween(count: Int, size: Int): List<SquareTexture> {
        if (between.size != count || between.any { it.size != size }) {
            between.forEach { it.delete() }
            between.clear()
            repeat(count) { between += SquareTexture(size) }
        }
        return between
    }

    private fun logStats(startedNanos: Long, request: SurfaceRequest) {
        val now = SystemClock.elapsedRealtimeNanos()
        if (statsFrames == 0) statsSince = now
        statsFrames++
        statsDrawMs += (now - startedNanos) / 1e6f
        if (statsFrames > 90) {
            Log.d(
                TAG, "%s: %.1f fps, %.1f ms per frame, camera %s, outputs %s".format(
                    programFilters, (statsFrames - 1) * 1e9f / (now - statsSince), statsDrawMs / statsFrames,
                    request.resolution, outputs.keys.map { it.size },
                )
            )
            statsFrames = 0
            statsDrawMs = 0f
        }
    }

    /** Ends the thread; the camera must not use [effect] any more. */
    fun release() {
        handler.post {
            input = null
            outputs.keys.toList().forEach { removeOutput(it) }
            programs.forEach { it.delete() }
            between.forEach { it.delete() }
            if (context != null) {
                GlUtil.destroyEglSurface(display, placeholder)
                GlUtil.destroyEglContext(display, context)
            }
            thread.quitSafely()
        }
    }

    private fun upOnScreen(rotation: Int) = when (rotation) {
        Surface.ROTATION_90 -> floatArrayOf(1f, 0f)
        Surface.ROTATION_180 -> floatArrayOf(0f, -1f)
        Surface.ROTATION_270 -> floatArrayOf(-1f, 0f)
        else -> floatArrayOf(0f, 1f)
    }

    private companion object {
        const val TAG = "PreviewFilter"
        val WHOLE = floatArrayOf(1f, 1f)
    }
}
