package io.github.kolyakorruptis.vinodon

import android.app.Application
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import io.github.kolyakorruptis.vinodon.mastodon.AccountStore
import io.github.kolyakorruptis.vinodon.mastodon.LoginFlow
import io.github.kolyakorruptis.vinodon.mastodon.MastodonClient
import io.github.kolyakorruptis.vinodon.session.Session
import io.github.kolyakorruptis.vinodon.stitch.Stitcher
import java.io.File

/** App-wide objects. They outlive screens, so a running stitch or login survives navigation. */
class VinodonApp : Application() {
    val settings by lazy { Settings(this) }
    val session by lazy { Session(File(filesDir, "session")) }
    val library by lazy { VideoLibrary(File(filesDir, "videos")) }
    val stitcher by lazy { Stitcher(this, library) }
    val mastodon by lazy { MastodonClient() }
    val accounts by lazy { AccountStore(this) }
    val login by lazy { LoginFlow(accounts, mastodon) }
}
