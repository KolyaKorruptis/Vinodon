package io.github.kolyakorruptis.vinodon

import android.app.Application
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import io.github.kolyakorruptis.vinodon.session.Session
import io.github.kolyakorruptis.vinodon.stitch.Stitcher
import java.io.File

/** App-wide objects. They outlive screens, so a running stitch survives navigation. */
class VinodonApp : Application() {
    val session by lazy { Session(File(filesDir, "session")) }
    val library by lazy { VideoLibrary(File(filesDir, "videos")) }
    val stitcher by lazy { Stitcher(this, library) }
}
