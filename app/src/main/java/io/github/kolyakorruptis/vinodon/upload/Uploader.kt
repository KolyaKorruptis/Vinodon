package io.github.kolyakorruptis.vinodon.upload

import android.content.Context
import android.util.Log
import io.github.kolyakorruptis.vinodon.BuildConfig
import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import io.github.kolyakorruptis.vinodon.mastodon.AccountStore
import io.github.kolyakorruptis.vinodon.mastodon.MastodonClient
import io.github.kolyakorruptis.vinodon.mastodon.MastodonException
import io.github.kolyakorruptis.vinodon.mastodon.Visibility
import io.github.kolyakorruptis.vinodon.media.AudioAnalysis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PostRequest(
    val text: String,
    val altText: String,
    val contentWarning: String?,
    val visibility: Visibility,
    val muted: Boolean,
    /** Stays the same for retries of one post, so the server never posts it twice. */
    val idempotencyKey: String,
)

data class UploadStatus(val videoId: String?, val state: UploadState)

sealed interface UploadState {
    data object Idle : UploadState
    data class Preparing(val progress: Float) : UploadState
    data class Uploading(val progress: Float) : UploadState
    data object Processing : UploadState
    data object Posting : UploadState
    data class Done(val url: String, val needsLogin: Boolean) : UploadState
    /** [detail] is the server's own answer, shown smaller below the message. */
    data class Failed(val message: String, val detail: String? = null) : UploadState
}

/** One post at a time; lives app-wide so it continues when you leave the Post screen. */
class Uploader(
    private val context: Context,
    private val scope: CoroutineScope,
    private val accounts: AccountStore,
    private val client: MastodonClient,
    private val library: VideoLibrary,
) {
    private val _status = MutableStateFlow(UploadStatus(null, UploadState.Idle))

    /** What the uploader is doing, and for which video, in one value so screens observe both. */
    val status: StateFlow<UploadStatus> = _status.asStateFlow()

    private fun set(state: UploadState, videoId: String? = _status.value.videoId) {
        val old = _status.value.state
        _status.value = UploadStatus(videoId, state)
        // Progress steps are too many to log; every change of step is logged.
        if (old.javaClass != state.javaClass) Log.i(TAG, "State: $state")
    }
    private var job: Job? = null

    val isBusy: Boolean
        get() = _status.value.state.let { it !is UploadState.Idle && it !is UploadState.Done && it !is UploadState.Failed }

    fun post(item: VideoItem, request: PostRequest) {
        if (isBusy) return
        set(UploadState.Preparing(0f), videoId = item.id)
        job = scope.launch {
            val temp = File(context.cacheDir, "upload.mp4")
            try {
                val url = run(item, request, temp)
                library.markPosted(item, url, request.visibility.needsLogin)
                set(UploadState.Done(url, request.visibility.needsLogin))
            } catch (e: MastodonException) {
                Log.w(TAG, "Posting failed: ${e.message} ${e.detail.orEmpty()}", e)
                set(UploadState.Failed(e.message ?: "Posting failed.", e.detail))
            } catch (e: kotlinx.coroutines.CancellationException) {
                Log.w(TAG, "Posting cancelled", e)
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Posting failed", e)
                set(UploadState.Failed("Couldn't prepare the video: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                // Debug builds keep the last upload version for checking it with ffprobe.
                if (BuildConfig.DEBUG) temp.renameTo(File(context.cacheDir, "last-upload.mp4")) else temp.delete()
            }
        }
    }

    /** Forget a finished or failed post (after its screen is left). */
    fun reset() {
        if (!isBusy) {
            set(UploadState.Idle, videoId = null)
        }
    }

    private suspend fun run(item: VideoItem, request: PostRequest, temp: File): String {
        val account = accounts.account.value ?: throw MastodonException("Connect your Mastodon account first.")
        val limits = client.instanceLimits(account.instance)
        val bitrate = uploadVideoBitrate(
            item.durationMs, limits.videoSizeLimit, Config.UPLOAD_AUDIO_BITRATE, Config.UPLOAD_MAX_BITRATE,
        ) ?: throw MastodonException(
            "This video is too long for ${account.instance}: it accepts videos up to " +
                "${limits.videoSizeLimit / (1024 * 1024)} MB."
        )

        // 1. Prepare the upload version (levelled sound or none).
        val gain = if (request.muted) 1f else withContext(Dispatchers.IO) { AudioAnalysis.levellingGain(item.video) }
        Log.i(TAG, "Upload: ${bitrate / 1000} kbit/s video, gain %.2f, muted ${request.muted}".format(gain))
        renderUpload(context, item.video, temp, request.muted, gain, bitrate) { p ->
            set(UploadState.Preparing(p))
        }

        // 2. Upload, then wait while the server processes the video.
        set(UploadState.Uploading(0f))
        val mediaId = client.uploadMedia(account, temp, request.altText) { p -> set(UploadState.Uploading(p)) }
        Log.i(TAG, "Uploaded media $mediaId: ${temp.length()} bytes, ${item.durationMs} ms")
        set(UploadState.Processing)
        val deadline = System.currentTimeMillis() + PROCESSING_TIMEOUT_MS
        while (!client.isMediaReady(account, mediaId)) {
            if (System.currentTimeMillis() > deadline) {
                throw MastodonException("${account.instance} is taking too long to process the video. Try again later.")
            }
            delay(2000)
        }

        // 3. Post.
        set(UploadState.Posting)
        return client.postStatus(account, request.text, mediaId, request.visibility, request.contentWarning, request.idempotencyKey)
    }

    private companion object {
        const val TAG = "Uploader"
        const val PROCESSING_TIMEOUT_MS = 10 * 60 * 1000L
    }
}
