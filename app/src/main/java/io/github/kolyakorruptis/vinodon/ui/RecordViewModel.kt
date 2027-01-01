package io.github.kolyakorruptis.vinodon.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.VinodonApp
import io.github.kolyakorruptis.vinodon.camera.VideoCamera
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class RecordViewModel(app: Application) : AndroidViewModel(app) {

    private val vinodon = app as VinodonApp
    val camera = VideoCamera(app)
    val session = vinodon.session
    val maxTotalMs = vinodon.settings.maxTotalMs
    val hasPinched = vinodon.settings.hasPinched
    val showFilters = vinodon.settings.showFilters
    private val stitcher = vinodon.stitcher

    /** Emits when stitching has started, so the screen can move on. */
    private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val finished: SharedFlow<Unit> = _finished

    /** How many times faster the next snippets run in the video, less than 1 for slow motion; the preview can't show that. */
    private val _speed = MutableStateFlow(1.0)
    val speed: StateFlow<Double> = _speed

    /** The zoom ratio while pinching and shortly after, otherwise null. */
    private val _shownZoom = MutableStateFlow<Float?>(null)
    val shownZoom: StateFlow<Float?> = _shownZoom
    private var hideZoom: Job? = null

    private var finishWhenSaved = false

    /** Saving a picture takes a moment; what happens to the snippets next has to wait for it. */
    private var saving: Job? = null

    init {
        // At the maximum total length, stop and finish automatically.
        viewModelScope.launch {
            camera.currentMs.collect { current ->
                if (camera.isRecording.value && session.totalMs + current / speed.value >= maxTotalMs.value) {
                    finishWhenSaved = true
                    camera.stopRecording()
                }
            }
        }
    }

    init {
        // The other camera may not manage slow motion.
        viewModelScope.launch {
            camera.slowdown.collect { if (it == 1 && _speed.value < 1) _speed.value = 1.0 }
        }
    }

    init {
        // Hidden filters couldn't be turned off any more.
        viewModelScope.launch {
            showFilters.collect { shown ->
                if (!shown) {
                    camera.setFilters(emptyList())
                    setSpeed(1.0)
                }
            }
        }
    }

    fun press() {
        if (session.totalMs >= maxTotalMs.value) return
        camera.startRecording(session.newSnippetFile(camera.filters.value, speed.value)) { file, startMs, isTap ->
            val before = saving
            saving = viewModelScope.launch {
                before?.join()
                if (isTap) session.addPicture(file, startMs) else session.add(file, startMs)
                if (finishWhenSaved || session.totalMs >= maxTotalMs.value) {
                    finishWhenSaved = false
                    finishSaved()
                }
            }
        }
    }

    fun setSpeed(speed: Double) {
        if (camera.isRecording.value) return
        _speed.value = speed
        camera.setSlowdown(if (speed < 1) (1 / speed).roundToInt() else 1)
    }

    fun release() = camera.stopRecording()

    /** [factor] is 1 for a drag with one finger. */
    fun pinch(factor: Float) {
        if (factor == 1f) return
        _shownZoom.value = camera.zoomBy(factor) ?: return
        vinodon.settings.setHasPinched()
        hideZoom?.cancel()
        hideZoom = viewModelScope.launch {
            delay(600)
            _shownZoom.value = null
        }
    }

    fun undo() {
        viewModelScope.launch {
            saving?.join()
            if (!camera.isRecording.value) session.undo()
        }
    }

    fun finish() {
        viewModelScope.launch {
            saving?.join()
            finishSaved()
        }
    }

    private fun finishSaved() {
        if (camera.isRecording.value) return
        val snippets = session.snippets.value
        if (snippets.isEmpty()) return
        // The snippets are only deleted once the video is safely in the library, and only
        // those that went into it.
        stitcher.start(snippets) { session.remove(snippets.map { it.file }) }
        _finished.tryEmit(Unit)
    }

    override fun onCleared() = camera.release()
}
