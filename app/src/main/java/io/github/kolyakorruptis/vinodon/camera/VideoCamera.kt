@file:Suppress("DEPRECATION") // Camera2CameraInfo import, see canVerifyFeatureCombinations()

package io.github.kolyakorruptis.vinodon.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.core.SessionConfig
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.featuregroup.GroupableFeature
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.GroupableFeatures
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import io.github.kolyakorruptis.vinodon.filter.Filter
import io.github.kolyakorruptis.vinodon.filter.PreviewFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import java.io.File

/**
 * CameraX preview + video recording, set up for stock-camera-like quality without user tuning:
 * the logical camera (so zoom switches lenses like the stock app), FHD 4:3 at the device's
 * tuned bitrate, SDR H.264, and stabilization where the phone supports it.
 *
 * Stabilization follows GrapheneOS Camera: where the platform can verify feature combinations
 * (API 35+ and a HAL that answers session-configuration queries), quality and stabilization go
 * into one preferred feature group and CameraX picks the best supported combination. Elsewhere
 * the pre-1.6 setters are used. The two kinds of setter must never be mixed: SessionConfig
 * throws if a feature group is combined with e.g. setQualitySelector().
 */
class VideoCamera(private val context: Context) {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    /** One press of the record button. Each has its own state, because its file is only finished after the next one may have begun. */
    private class Press(val file: File, val onFinished: (File, Long?, Boolean) -> Unit) {
        val at = SystemClock.elapsedRealtime()
        var isTap = false
        var hasData = false
        var recording: Recording? = null
    }

    /** The press being recorded. */
    private var current: Press? = null

    /** A press that came while the tap before it was still waiting for its picture. */
    private var next: Press? = null
    private var deviceRotation = Surface.ROTATION_0

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    /** Shows the preview instead of [surfaceRequest] while a filter is on. */
    private val _filteredPreview = MutableStateFlow<PreviewFilter?>(null)
    val filteredPreview: StateFlow<PreviewFilter?> = _filteredPreview.asStateFlow()

    private val _lensFacing = MutableStateFlow(CameraSelector.LENS_FACING_BACK)
    val lensFacing: StateFlow<Int> = _lensFacing.asStateFlow()

    /** The filters shown in the preview, oldest first; recordings themselves stay unfiltered, see [Filter]. */
    private val _filters = MutableStateFlow(emptyList<Filter>())
    val filters: StateFlow<List<Filter>> = _filters.asStateFlow()

    /** How many times slower the next snippets run in the video, which needs more pictures per second; 1 is off. */
    private val _slowdown = MutableStateFlow(1)
    val slowdown: StateFlow<Int> = _slowdown.asStateFlow()

    /** What this camera can do of that. */
    private val _slowdowns = MutableStateFlow(emptyList<Int>())
    val slowdowns: StateFlow<List<Int>> = _slowdowns.asStateFlow()

    private var previewFilter: PreviewFilter? = null
    private var boundLens: Int? = null

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    /** Length of the snippet being recorded right now, in ms. */
    private val _currentMs = MutableStateFlow(0L)
    val currentMs: StateFlow<Long> = _currentMs.asStateFlow()

    /** What the camera actually gave us; shown in debug builds for the quality checks. */
    private val _diagnostics = MutableStateFlow("")
    val diagnostics: StateFlow<String> = _diagnostics.asStateFlow()
    private var bindInfo = ""
    private var featureInfo = ""
    private var latencyInfo = ""

    suspend fun bind(owner: LifecycleOwner) {
        val p = provider ?: ProcessCameraProvider.getInstance(context).await().also { provider = it }
        var selector = selectorFor(_lensFacing.value)
        if (!p.hasCamera(selector)) {
            // Some devices (and emulators) have only one camera.
            _lensFacing.value = if (_lensFacing.value == CameraSelector.LENS_FACING_BACK) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                CameraSelector.LENS_FACING_BACK
            }
            selector = selectorFor(_lensFacing.value)
        }
        val info = p.getCameraInfo(selector)

        // Without a filter, the preview comes straight from the camera.
        val filtered = _filters.value.takeIf { it.isNotEmpty() }?.let { filters ->
            val processor = previewFilter ?: PreviewFilter(onError = ::onFilterError).also { previewFilter = it }
            processor.filters = filters
            processor.deviceRotation = deviceRotation
            processor.mirrored = _lensFacing.value == CameraSelector.LENS_FACING_FRONT
            processor
        }
        // Switching a filter on or off binds again; that must not change the zoom.
        val zoomBefore = camera?.cameraInfo?.zoomState?.value?.zoomRatio.takeIf { boundLens == _lensFacing.value }

        val possible = SLOWDOWNS.filter { slowSetup(info, it) != null }
        _slowdowns.value = possible
        if (_slowdown.value !in possible) _slowdown.value = 1
        val setup = (if (_slowdown.value > 1) slowSetup(info, _slowdown.value) else null)
            ?: setup(info, NORMAL_FPS, withStabilization = true).also { _slowdown.value = 1 }
        setup.preview.setSurfaceProvider(mainExecutor) { request ->
            _surfaceRequest.value = request.takeIf { filtered == null }
            _filteredPreview.value = filtered
            filtered?.showCamera(request)
        }
        if (setup.usesFeatures) {
            setup.config.setFeatureSelectionListener(mainExecutor) { selected ->
                featureInfo = "granted: " + selected.joinToString { describe(it) }.ifEmpty { "nothing" }
                publishDiagnostics()
            }
        }

        p.unbindAll()
        camera = p.bindToLifecycle(owner, selector, setup.config)
        videoCapture = setup.video
        boundLens = _lensFacing.value
        if (zoomBefore != null) camera?.cameraControl?.setZoomRatio(zoomBefore)

        val zoom = camera?.cameraInfo?.zoomState?.value
        bindInfo = buildString {
            append(if (_lensFacing.value == CameraSelector.LENS_FACING_BACK) "back" else "front")
            append(" · ${setup.fps} fps, slow: ").append(possible.ifEmpty { "no" })
            append("\nstab: ").append(setup.stabilization)
            if (zoom != null) append(" · zoom %.2f–%.1f×".format(zoom.minZoomRatio, zoom.maxZoomRatio))
        }
        featureInfo = ""
        publishDiagnostics()
    }

    private class Setup(
        val preview: Preview, val video: VideoCapture<Recorder>, val config: SessionConfig,
        val fps: Int, val usesFeatures: Boolean, val stabilization: String,
    )

    /**
     * The camera set up for running [slowdown] times slower in the video, steady if possible; null
     * if this camera can't do that outside of its special high-speed mode.
     */
    private fun slowSetup(info: CameraInfo, slowdown: Int): Setup? {
        // Only fixed rates: with others, the camera would take fewer pictures in low light.
        val fps = slowMotionFps(info.supportedFrameRateRanges.filter { it.lower == it.upper }.map { it.upper }, slowdown) ?: return null
        return listOf(true, false).firstNotNullOfOrNull { steady ->
            try {
                setup(info, fps, steady).takeIf { info.isSessionConfigSupported(it.config) }
            } catch (e: IllegalArgumentException) {
                Log.i(TAG, "No $fps fps, steady: $steady", e)
                null
            }
        }
    }

    private fun setup(info: CameraInfo, fps: Int, withStabilization: Boolean): Setup {
        val previewStab = withStabilization && Preview.getPreviewCapabilities(info).isStabilizationSupported
        val recorderStab = withStabilization && Recorder.getVideoCapabilities(info).isStabilizationSupported
        // There are no features for other frame rates.
        val useFeatureGroup = fps in listOf(NORMAL_FPS, 60) && canVerifyFeatureCombinations(info) && (previewStab || recorderStab)

        // 4:3, not 16:9: the square video is cut from the middle of the frame, and a square
        // from a 4:3 frame shows about a third more of the scene (and has 1440 px to scale down
        // from instead of 1080). The stock camera records selfies in 4:3 too.
        val recorder = Recorder.Builder().setAspectRatio(AspectRatio.RATIO_4_3).apply {
            if (!useFeatureGroup) {
                setQualitySelector(
                    QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD))
                )
            }
        }.build()

        val videoBuilder = VideoCapture.Builder(recorder)
            // Selfies are saved unmirrored, as others see you (like the stock camera's default);
            // only the viewfinder shows a mirror image.
            .setMirrorMode(MirrorMode.MIRROR_MODE_OFF)
            .setTargetRotation(deviceRotation)

        // Same 4:3 shape as the recording, so the square viewfinder's centre crop shows
        // exactly the part of the frame that ends up in the square video.
        val previewBuilder = Preview.Builder().setResolutionSelector(
            ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
        )

        val stabilization = when {
            useFeatureGroup -> "via feature group"
            // Preview stabilization steadies preview and recording alike (what you see is what you get).
            previewStab -> { previewBuilder.setPreviewStabilizationEnabled(true); "preview (legacy setter)" }
            recorderStab -> { videoBuilder.setVideoStabilizationEnabled(true); "video only (legacy setter)" }
            else -> "none"
        }

        val preview = previewBuilder.build()
        val video = videoBuilder.build()
        val config = SessionConfig.Builder(preview, video).apply {
            if (useFeatureGroup) {
                if (fps == 60) setRequiredFeatureGroup(GroupableFeature.FPS_60)
                // Order = priority: CameraX drops trailing features first. Both stabilization
                // kinds share one feature type, so at most one of them is chosen.
                setPreferredFeatureGroup(
                    GroupableFeatures.FHD_RECORDING,
                    GroupableFeature.PREVIEW_STABILIZATION,
                    GroupableFeatures.VIDEO_STABILIZATION,
                )
            } else if (fps != NORMAL_FPS) {
                setFrameRateRange(Range(fps, fps))
            }
        }.build()
        return Setup(preview, video, config, fps, useFeatureGroup, stabilization)
    }

    /** Called with the phone's physical orientation; the UI itself stays portrait. */
    fun setDeviceRotation(rotation: Int) {
        deviceRotation = rotation
        // The rotation of a recording is fixed when it starts.
        if (current == null) applyRotation()
    }

    private fun applyRotation() {
        videoCapture?.targetRotation = deviceRotation
        previewFilter?.deviceRotation = deviceRotation
    }

    fun flip() {
        if (current != null) return
        _lensFacing.value = if (_lensFacing.value == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        // RecordScreen rebinds when lensFacing changes.
    }

    fun setFilters(filters: List<Filter>) {
        if (current != null) return
        _filters.value = filters
        if (filters.isNotEmpty()) previewFilter?.filters = filters
        // RecordScreen rebinds when the first filter comes on or the last one goes off.
    }

    fun setSlowdown(slowdown: Int) {
        if (current != null || slowdown == _slowdown.value) return
        videoCapture = null // Nothing can be recorded at the old rate any more.
        _slowdown.value = slowdown
        // RecordScreen rebinds when it changes.
    }

    private fun onFilterError(e: Throwable) {
        Log.e(TAG, "Preview filter failed", e)
        mainExecutor.execute { _filters.value = emptyList() }
    }

    /** When the recording screen is gone for good. */
    fun release() {
        provider?.unbindAll()
        _filteredPreview.value = null
        previewFilter?.release()
        previewFilter = null
    }

    /** Returns the new zoom ratio, or null while there is no camera. */
    fun zoomBy(factor: Float): Float? {
        val cam = camera ?: return null
        val state = cam.cameraInfo.zoomState.value ?: return null
        val ratio = (state.zoomRatio * factor).coerceIn(state.minZoomRatio, state.maxZoomRatio)
        cam.cameraControl.setZoomRatio(ratio)
        return ratio
    }

    /**
     * Starts recording into [file]. [onFinished] gets the file once it is finalized (the session
     * checks whether it holds usable video: very short presses can end up empty), and when its first
     * frame was taken (elapsedRealtime). Its last argument tells whether it was only a tap.
     */
    fun startRecording(file: File, onFinished: (File, Long?, Boolean) -> Unit) {
        val press = Press(file, onFinished)
        when {
            current == null -> begin(press)
            current?.isTap == true && next == null -> next = press
        }
    }

    @SuppressLint("MissingPermission")
    private fun begin(press: Press) {
        val video = videoCapture ?: return
        applyRotation()
        var startMs = -1L
        var firstDataMs = -1L
        // CameraX doesn't tell when the first frame was taken. "Now minus the recorded length" is
        // that moment plus the delay of the report, so the smallest value is the closest.
        var firstFrameAt: Long? = null
        val pending = video.output.prepareRecording(context, FileOutputOptions.Builder(press.file).build())
        if (hasAudioPermission()) pending.withAudioEnabled()

        press.recording = try {
            pending.start(mainExecutor) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> startMs = SystemClock.elapsedRealtime() - press.at
                    is VideoRecordEvent.Status -> {
                        val ms = event.recordingStats.recordedDurationNanos / 1_000_000
                        if (ms > 0) {
                            val at = SystemClock.elapsedRealtime() - ms
                            firstFrameAt = minOf(firstFrameAt ?: at, at)
                        }
                        if (firstDataMs < 0 && ms > 0) {
                            firstDataMs = SystemClock.elapsedRealtime() - press.at
                            latencyInfo = "press→start $startMs ms, press→first data $firstDataMs ms"
                            publishDiagnostics()
                        }
                        if (current === press) {
                            _currentMs.value = ms
                            if (ms > 0) {
                                press.hasData = true
                                if (press.isTap) stopNow(press)
                            }
                        }
                    }
                    is VideoRecordEvent.Finalize -> {
                        if (event.hasError()) Log.w(TAG, "Finalize error ${event.error}", event.cause)
                        if (current == null || current === press) _currentMs.value = 0
                        press.onFinished(press.file, firstFrameAt, press.isTap)
                    }
                }
            }
        } catch (e: IllegalStateException) {
            // The previous snippet is still being finalized.
            Log.w(TAG, "Could not start recording", e)
            null
        }
        current = press.takeIf { it.recording != null }
        _isRecording.value = current != null
        if (press.isTap) stopWithoutPicture(press)
    }

    /**
     * Ends the recording. After a short tap there usually is no picture yet: then it goes on until
     * the first one has arrived.
     */
    fun stopRecording() {
        val press = next ?: current ?: return
        if (press.isTap) return
        press.isTap = SystemClock.elapsedRealtime() - press.at < TAP_MS
        when {
            press === next -> if (!press.isTap) next = null // Its turn never came.
            press.isTap && !press.hasData -> stopWithoutPicture(press)
            else -> stopNow(press)
        }
    }

    /** In case the first picture doesn't come at all. */
    private fun stopWithoutPicture(press: Press) {
        Handler(Looper.getMainLooper()).postDelayed({ stopNow(press) }, FIRST_DATA_MS)
    }

    private fun stopNow(press: Press) {
        if (current !== press) return
        press.recording?.stop()
        current = null
        _currentMs.value = 0
        next?.let {
            next = null
            begin(it)
            return
        }
        _isRecording.value = false
        applyRotation()
    }

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /**
     * Whether CameraX can really check feature combinations on this camera. Below API 35, or with
     * a HAL that doesn't answer session-configuration queries, CameraX treats "can't check" as
     * "unsupported" and a feature group would silently resolve to almost nothing.
     */
    // Camera2CameraInfo is deprecated in 1.7 in favour of CameraInfo extension properties;
    // GrapheneOS Camera still uses it too. Switch when the replacement is documented.
    @SuppressLint("UnsafeOptInUsageError")
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun canVerifyFeatureCombinations(info: CameraInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return false
        val version = try {
            Camera2CameraInfo.from(info)
                .getCameraCharacteristic(CameraCharacteristics.INFO_SESSION_CONFIGURATION_QUERY_VERSION)
        } catch (e: IllegalArgumentException) {
            null
        }
        return (version ?: 0) >= Build.VERSION_CODES.VANILLA_ICE_CREAM
    }

    private fun describe(feature: GroupableFeature): String = when (feature) {
        GroupableFeatures.FHD_RECORDING -> "FHD"
        GroupableFeature.PREVIEW_STABILIZATION -> "preview stabilization"
        GroupableFeatures.VIDEO_STABILIZATION -> "video stabilization"
        GroupableFeature.FPS_60 -> "60 fps"
        else -> feature.toString()
    }

    private fun publishDiagnostics() {
        _diagnostics.value = listOf(bindInfo, featureInfo, latencyInfo).filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun selectorFor(lensFacing: Int) =
        if (lensFacing == CameraSelector.LENS_FACING_BACK) CameraSelector.DEFAULT_BACK_CAMERA
        else CameraSelector.DEFAULT_FRONT_CAMERA

    private companion object {
        const val TAG = "VideoCamera"

        /** Half and a quarter of the speed, if the camera is fast enough, see [slowMotionFps]. */
        val SLOWDOWNS = listOf(2, 4)

        /** A shorter press takes a single picture. */
        const val TAP_MS = 400L

        /** The first picture takes about 0.3 s; if it doesn't come at all, stop waiting. */
        const val FIRST_DATA_MS = 2_000L
    }
}

private const val NORMAL_FPS = 30

/** As in the cinema; with fewer pictures per second, movement gets choppy. */
private const val LEAST_FPS = 24

/**
 * Which of the camera's [rates] to record with for a video [slowdown] times slower: as close as
 * possible to the usual rate once it is slowed down; null if none is fast enough.
 */
internal fun slowMotionFps(rates: List<Int>, slowdown: Int): Int? =
    rates.filter { it in LEAST_FPS * slowdown..NORMAL_FPS * slowdown }.maxOrNull()
