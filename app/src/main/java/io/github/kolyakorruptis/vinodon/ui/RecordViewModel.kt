package io.github.kolyakorruptis.vinodon.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kolyakorruptis.vinodon.VinodonApp
import io.github.kolyakorruptis.vinodon.camera.VideoCamera
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class RecordViewModel(app: Application) : AndroidViewModel(app) {

    private val vinodon = app as VinodonApp
    val camera = VideoCamera(app)
    val session = vinodon.session
    val maxTotalMs = vinodon.settings.maxTotalMs
    val hasPinched = vinodon.settings.hasPinched
    private val stitcher = vinodon.stitcher

    /** Emits when stitching has started, so the screen can move on. */
    private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val finished: SharedFlow<Unit> = _finished

    private var finishWhenSaved = false

    init {
        // At the maximum total length, stop and finish automatically.
        viewModelScope.launch {
            camera.currentMs.collect { current ->
                if (camera.isRecording.value && session.totalMs + current >= maxTotalMs.value) {
                    finishWhenSaved = true
                    camera.stopRecording()
                }
            }
        }
    }

    fun press() {
        if (session.totalMs >= maxTotalMs.value) return
        camera.startRecording(session.newSnippetFile(camera.filter.value)) { file ->
            session.add(file)
            if (finishWhenSaved) {
                finishWhenSaved = false
                finish()
            }
        }
    }

    fun release() = camera.stopRecording()

    /** [factor] is 1 for a drag with one finger. */
    fun pinch(factor: Float) {
        if (factor == 1f) return
        camera.zoomBy(factor)
        vinodon.settings.setHasPinched()
    }

    fun undo() {
        if (!camera.isRecording.value) session.undo()
    }

    fun finish() {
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
