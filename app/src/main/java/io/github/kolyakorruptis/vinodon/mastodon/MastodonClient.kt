package io.github.kolyakorruptis.vinodon.mastodon

import io.github.kolyakorruptis.vinodon.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A Mastodon API error with a message fit to show. */
class MastodonException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** What the server says about its OAuth support (Mastodon 4.3+); null fields on older servers. */
class OAuthServerInfo(val supportsPkce: Boolean, val supportsProfileScope: Boolean)

class ClientCredentials(val clientId: String, val clientSecret: String, val scopes: String)

class Token(val accessToken: String, val scopes: String)

class AccountInfo(val acct: String, val displayName: String)

/** The few Mastodon API calls Vinodon needs. All calls run on the IO dispatcher. */
class MastodonClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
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
