package io.github.kolyakorruptis.vinodon.mastodon

import io.github.kolyakorruptis.vinodon.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A Mastodon API error with a message fit to show; [detail] is the server's own answer, if that helps. */
class MastodonException(message: String, cause: Throwable? = null, val detail: String? = null) :
    Exception(message, cause)

/**
 * The server took the upload but failed to process it. Mastodon words every such failure as a
 * thumbnail error, so its answer is only the detail, kept verbatim for bug reports.
 */
fun processingFailed(instance: String, httpCode: Int, serverError: String?) = MastodonException(
    "The server couldn't process this video.",
    detail = if (serverError.isNullOrBlank()) "$instance answered: HTTP $httpCode"
    else "$instance answered: \"$serverError\" (HTTP $httpCode)",
)

/** What the server says about its OAuth support (Mastodon 4.3+); null fields on older servers. */
class OAuthServerInfo(val supportsPkce: Boolean, val supportsProfileScope: Boolean)

class ClientCredentials(val clientId: String, val clientSecret: String, val scopes: String)

class Token(val accessToken: String, val scopes: String)

class AccountInfo(val acct: String, val displayName: String)

/** The server's limits that matter for posting a video. */
class InstanceLimits(val videoSizeLimit: Long, val maxCharacters: Int) {
    companion object {
        /** Mastodon's defaults (99 MB since 4.2, 500 characters). */
        val DEFAULT = InstanceLimits(99L * 1024 * 1024, 500)
    }
}

enum class Visibility(val apiValue: String, val label: String, val description: String) {
    PUBLIC("public", "Public", "Anyone, also in public timelines"),
    UNLISTED("unlisted", "Quiet public", "Anyone, but not in public timelines or trends"),
    PRIVATE("private", "Followers only", "Only your followers"),
    DIRECT("direct", "Mentions only", "Only people you @mention in the text"),
    ;

    /** Whether the web page of such a post only shows when logged in. */
    val needsLogin: Boolean get() = this == PRIVATE || this == DIRECT
}

/** The few Mastodon API calls Vinodon needs. All calls run on the IO dispatcher. */
class MastodonClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    /** Uploads can take minutes on a slow connection. */
    private val uploadHttp = http.newBuilder()
        .writeTimeout(10, TimeUnit.MINUTES)
        .readTimeout(5, TimeUnit.MINUTES)
        .build()

    /** Reads the server's OAuth metadata. Older servers lack it; that is not an error. */
    suspend fun oauthServerInfo(instance: String): OAuthServerInfo = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://$instance/.well-known/oauth-authorization-server").build()
        val response = execute(request, instance)
        response.use {
            if (!it.isSuccessful) return@withContext OAuthServerInfo(supportsPkce = false, supportsProfileScope = false)
            val json = parse(it)
            val methods = json.optJSONArray("code_challenge_methods_supported")
            val scopes = json.optJSONArray("scopes_supported")
            OAuthServerInfo(
                supportsPkce = methods?.let { a -> (0 until a.length()).any { i -> a.optString(i) == "S256" } } == true,
                supportsProfileScope = scopes?.let { a -> (0 until a.length()).any { i -> a.optString(i) == "profile" } } == true,
            )
        }
    }

    suspend fun registerApp(instance: String, redirectUri: String, scopes: String): ClientCredentials =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder()
                .add("client_name", "Vinodon")
                .add("redirect_uris", redirectUri)
                .add("scopes", scopes)
                .build()
            val request = Request.Builder().url("https://$instance/api/v1/apps").post(body).build()
            val json = expectJson(execute(request, instance), "register Vinodon with $instance")
            ClientCredentials(json.getString("client_id"), json.getString("client_secret"), scopes)
        }

    suspend fun exchangeCode(
        instance: String,
        client: ClientCredentials,
        code: String,
        redirectUri: String,
        codeVerifier: String?,
    ): Token = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("client_id", client.clientId)
            .add("client_secret", client.clientSecret)
            .add("redirect_uri", redirectUri)
            .add("scope", client.scopes)
            .apply { if (codeVerifier != null) add("code_verifier", codeVerifier) }
            .build()
        val request = Request.Builder().url("https://$instance/oauth/token").post(body).build()
        val json = expectJson(execute(request, instance), "finish the login")
        Token(json.getString("access_token"), json.optString("scope", client.scopes))
    }

    suspend fun verifyCredentials(instance: String, accessToken: String): AccountInfo = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://$instance/api/v1/accounts/verify_credentials")
            .header("Authorization", "Bearer $accessToken")
            .build()
        val json = expectJson(execute(request, instance), "read your account")
        AccountInfo(json.getString("acct"), json.optString("display_name").ifEmpty { json.getString("username") })
    }

    /** Video size and text length limits; Mastodon's defaults where the server doesn't say. */
    suspend fun instanceLimits(instance: String): InstanceLimits = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://$instance/api/v2/instance").build()
        val json = try {
            expectJson(execute(request, instance), "read $instance's limits")
        } catch (e: MastodonException) {
            return@withContext InstanceLimits.DEFAULT
        }
        val config = json.optJSONObject("configuration")
        InstanceLimits(
            videoSizeLimit = config?.optJSONObject("media_attachments")?.optLong("video_size_limit")
                ?.takeIf { it > 0 } ?: InstanceLimits.DEFAULT.videoSizeLimit,
            maxCharacters = config?.optJSONObject("statuses")?.optInt("max_characters")
                ?.takeIf { it > 0 } ?: InstanceLimits.DEFAULT.maxCharacters,
        )
    }

    /**
     * Uploads a video with its alt text. Returns the media ID; the server may still be
     * processing it (see [isMediaReady]).
     */
    suspend fun uploadMedia(
        account: Account,
        file: File,
        description: String,
        onProgress: (Float) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "video.mp4", ProgressFileBody(file, "video/mp4".toMediaType(), onProgress))
            .apply { if (description.isNotBlank()) addFormDataPart("description", description) }
            .build()
        val request = Request.Builder()
            .url("https://${account.instance}/api/v2/media")
            .header("Authorization", "Bearer ${account.accessToken}")
            .post(body)
            .build()
        val response = try {
            uploadHttp.newCall(request).execute()
        } catch (e: IOException) {
            throw MastodonException("The upload was interrupted. Check your connection and try again.", e)
        }
        val json = expectJson(response, "upload the video")
        json.getString("id")
    }

    /** True once the server has finished processing an uploaded video. */
    suspend fun isMediaReady(account: Account, mediaId: String): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://${account.instance}/api/v1/media/$mediaId")
            .header("Authorization", "Bearer ${account.accessToken}")
            .build()
        val response = execute(request, account.instance)
        if (response.code == 206) {
            response.close()
            return@withContext false
        }
        if (response.code == 422) {
            val error = response.use {
                try { parse(it).optString("error") } catch (e: MastodonException) { null }
            }
            throw processingFailed(account.instance, 422, error)
        }
        val json = expectJson(response, "check the uploaded video")
        !json.isNull("url")
    }

    /**
     * Posts a status with one video and returns its web address. [idempotencyKey] makes a retry
     * of the same post safe: the server won't create it twice.
     */
    suspend fun postStatus(
        account: Account,
        text: String,
        mediaId: String,
        visibility: Visibility,
        contentWarning: String?,
        idempotencyKey: String,
    ): String = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("status", text)
            .add("media_ids[]", mediaId)
            .add("visibility", visibility.apiValue)
            .apply { if (!contentWarning.isNullOrBlank()) add("spoiler_text", contentWarning) }
            .build()
        val request = Request.Builder()
            .url("https://${account.instance}/api/v1/statuses")
            .header("Authorization", "Bearer ${account.accessToken}")
            .header("Idempotency-Key", idempotencyKey)
            .post(body)
            .build()
        val json = expectJson(execute(request, account.instance), "post")
        json.optString("url").ifEmpty { json.getString("uri") }
    }

    /** Best effort: a failure here must not stop a logout. */
    suspend fun revoke(instance: String, client: ClientCredentials, accessToken: String) = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("client_id", client.clientId)
            .add("client_secret", client.clientSecret)
            .add("token", accessToken)
            .build()
        val request = Request.Builder().url("https://$instance/oauth/revoke").post(body).build()
        try {
            execute(request, instance).close()
        } catch (e: MastodonException) {
            // Ignore: the token is forgotten locally either way.
        }
    }

    private fun execute(request: Request, instance: String): Response = try {
        http.newCall(request).execute()
    } catch (e: IOException) {
        throw MastodonException("Couldn't reach $instance. Check the address and your connection.", e)
    }

    private fun expectJson(response: Response, what: String): JSONObject = response.use {
        val json = try { parse(it) } catch (e: MastodonException) { null }
        if (!it.isSuccessful) {
            val detail = json?.optString("error_description")?.ifEmpty { null } ?: json?.optString("error")?.ifEmpty { null }
            throw MastodonException("Couldn't $what (HTTP ${it.code})" + (detail?.let { d -> ": $d" } ?: "."))
        }
        json ?: throw MastodonException("Couldn't $what: unexpected answer from the server.")
    }

    private fun parse(response: Response): JSONObject = try {
        JSONObject(response.body?.string().orEmpty())
    } catch (e: Exception) {
        throw MastodonException("Unexpected answer from the server.", e)
    }

    private companion object {
        const val USER_AGENT = "Vinodon/${BuildConfig.VERSION_NAME} (Android)"
    }
}

/** A file request body that reports how much of it was sent. */
private class ProgressFileBody(
    private val file: File,
    private val type: MediaType,
    private val onProgress: (Float) -> Unit,
) : RequestBody() {
    override fun contentType() = type
    override fun contentLength() = file.length()
    override fun writeTo(sink: BufferedSink) {
        val total = file.length().coerceAtLeast(1)
        var sent = 0L
        file.source().use { source ->
            while (true) {
                val read = source.read(sink.buffer, 64 * 1024)
                if (read == -1L) break
                sink.emit()
                sent += read
                onProgress(sent.toFloat() / total)
            }
        }
    }
}
