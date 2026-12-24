package io.github.kolyakorruptis.vinodon.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.camera.VideoCamera
import io.github.kolyakorruptis.vinodon.session.Session
import kotlinx.coroutines.launch
import java.io.File

class RecordViewModel(app: Application) : AndroidViewModel(app) {

    val camera = VideoCamera(app)
    val session = Session(File(app.filesDir, "session"))

    init {
        // Stop at the maximum total length.
        viewModelScope.launch {
            camera.currentMs.collect { current ->
                if (camera.isRecording.value && session.totalMs + current >= Config.MAX_TOTAL_MS) {
                    camera.stopRecording()
                }
            }
        }
    }

    fun press() {
        if (session.totalMs >= Config.MAX_TOTAL_MS) return
        camera.startRecording(session.newSnippetFile()) { file -> session.add(file) }
    }

    fun release() = camera.stopRecording()

    fun undo() {
        if (!camera.isRecording.value) session.undo()
    }
}
