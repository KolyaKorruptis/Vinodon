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
import androidx.camera.core.SurfaceRequest
import androidx.media3.common.C
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import io.github.kolyakorruptis.vinodon.BuildConfig
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Shows [Filter]s live in the viewfinder: takes the preview's frames from the camera ([showCamera])
 * and draws them on the screen ([setScreen]). [onError] is called on the filter's own thread.
 *
 * Not a CameraX effect on purpose: when the camera can't deliver preview and recording separately
 * (at 60 fps on a Galaxy S25, for one), CameraX makes both from one stream and runs an effect for
 * the preview on that, so the recording would get the filter too, and once more when stitching.
 */
class PreviewFilter(private val onError: (Throwable) -> Unit) {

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

    // Everything below is used on [thread] only.
    private var display: EGLDisplay? = null
    private var context: EGLContext? = null
    private var placeholder: EGLSurface? = null
    private var programs = emptyList<GlProgram>()
    private var programFilters = emptyList<Filter>()
    private val between = mutableListOf<SquareTexture>()
    private var input: SurfaceTexture? = null
    /** From the square on the screen to the camera's frame; null until CameraX has told how the frame lies. */
    private var matrix: FloatArray? = null
    private var screen: Screen? = null
    private var statsFrames = 0
    private var statsSince = 0L
    private var statsDrawMs = 0f

    private class Screen(val surface: Surface, val eglSurface: EGLSurface, val width: Int, val height: Int)

    /** Answers the preview's [request] for somewhere to put its frames. */
    fun showCamera(request: SurfaceRequest) {
        handler.post {
            try {
                setUpGl()
                val textureId = GlUtil.createExternalTexture()
                val texture = SurfaceTexture(textureId)
                val size = request.resolution
                texture.setDefaultBufferSize(size.width, size.height)
                val surface = Surface(texture)
                input = texture
                matrix = null
                request.setTransformationInfoListener(executor) {
                    if (input === texture) {
                        val crop = it.cropRect
                        matrix = screenToFrame(
                            size.width, size.height, crop.left, crop.top, crop.right, crop.bottom,
                            it.rotationDegrees, it.isMirroring,
                        )
                    }
                }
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
    }

    /** Draws on [surface] from now on; also to be called when its size changes. */
    fun setScreen(surface: Surface, width: Int, height: Int) {
        handler.post {
            try {
                setUpGl()
                val before = screen
                if (before?.surface === surface) {
                    // The same window can't have two EGL surfaces.
                    screen = Screen(surface, before.eglSurface, width, height)
                } else {
                    dropScreen()
                    val eglSurface = GlUtil.createEglSurface(display!!, surface, C.COLOR_TRANSFER_SDR, false)
                    screen = Screen(surface, eglSurface, width, height)
                }
            } catch (e: Exception) {
                onError(e)
            }
        }
    }

    /** Waits until nothing draws on [surface] any more, because Android takes it away right after. */
    fun removeScreen(surface: Surface) {
        val done = CountDownLatch(1)
        val posted = handler.post {
            if (screen?.surface === surface) dropScreen()
            done.countDown()
        }
        if (posted) done.await(1, TimeUnit.SECONDS)
    }

    private fun dropScreen() {
        val old = screen ?: return
        screen = null
        GlUtil.focusEglSurface(display!!, context!!, placeholder!!, 1, 1)
        GlUtil.destroyEglSurface(display, old.eglSurface)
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
            val matrix = matrix ?: return
            val screen = screen ?: return
            val programs = programsFor(filters)
            if (programs.isEmpty()) return
            GlUtil.focusEglSurface(display!!, context!!, screen.eglSurface, screen.width, screen.height)
            val steps = texturesBetween(programs.size - 1, minOf(screen.width, screen.height))
            val square = squareScale(screen.width, screen.height)
            programs.forEachIndexed { i, program ->
                val target = steps.getOrNull(i)
                if (target != null) {
                    GlUtil.focusFramebufferUsingCurrentContext(target.framebuffer, target.size, target.size)
                } else if (i > 0) {
                    GlUtil.focusEglSurface(display!!, context!!, screen.eglSurface, screen.width, screen.height)
                }
                program.use()
                program.setSamplerTexIdUniform("uTexture", if (i == 0) textureId else steps[i - 1].texture, 0)
                program.setFloatsUniformIfPresent("uMatrix", matrix)
                program.setFloatsUniform("uIn", WHOLE)
                program.setFloatsUniform("uOut", if (target == null) square else WHOLE)
                program.setFloatsUniformIfPresent("uUp", upOnScreen(deviceRotation))
                program.setFloatsUniformIfPresent("uSide", floatArrayOf(if (mirrored) -1f else 1f))
                program.setFloatsUniformIfPresent("uTime", floatArrayOf(Filter.clock(started / 1_000_000)))
                program.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            }
            EGLExt.eglPresentationTimeANDROID(display, screen.eglSurface, texture.timestamp)
            EGL14.eglSwapBuffers(display, screen.eglSurface)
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
                TAG, "%s: %.1f fps, %.1f ms per frame, camera %s, screen %s".format(
                    programFilters, (statsFrames - 1) * 1e9f / (now - statsSince), statsDrawMs / statsFrames,
                    request.resolution, screen?.let { "${it.width}x${it.height}" },
                )
            )
            statsFrames = 0
            statsDrawMs = 0f
        }
    }

    /** Ends the thread; nothing may be shown here any more. */
    fun release() {
        handler.post {
            input = null
            dropScreen()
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
