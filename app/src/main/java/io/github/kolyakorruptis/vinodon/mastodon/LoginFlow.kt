package io.github.kolyakorruptis.vinodon.mastodon

import android.net.Uri
import android.util.Base64
import io.github.kolyakorruptis.vinodon.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom

sealed interface LoginState {
    data object Idle : LoginState
    data object Working : LoginState
    /** Show this URL (the server's login and permission page) in a browser tab. */
    data class OpenBrowser(val url: Uri) : LoginState
    data class Failed(val message: String) : LoginState
}

/**
 * Mastodon's OAuth login: register Vinodon on the server (once per server), open the server's
 * own login and permission page in a browser tab, then trade the returned code for a token.
 * Uses PKCE where the server supports it (Mastodon 4.3+).
 */
class LoginFlow(private val store: AccountStore, private val client: MastodonClient) {

    private val _state = MutableStateFlow<LoginState>(LoginState.Idle)
    val state: StateFlow<LoginState> = _state.asStateFlow()

    suspend fun start(input: String) {
        val instance = normalizeInstance(input) ?: run {
            _state.value = LoginState.Failed("That doesn't look like a server address, e.g. mastodon.social.")
            return
        }
        _state.value = LoginState.Working
        try {
            val info = client.oauthServerInfo(instance)
            // "profile" only allows reading your own profile; servers before 4.3 lack it.
            val scopes = "write:media write:statuses " + if (info.supportsProfileScope) "profile" else "read:accounts"
            val credentials = store.client(instance)?.takeIf { it.scopes == scopes }
                ?: client.registerApp(instance, REDIRECT_URI, scopes).also { store.saveClient(instance, it) }

            val state = randomToken()
            val verifier = if (info.supportsPkce) randomToken() else null
            store.pendingLogin = PendingLogin(instance, credentials, state, verifier)

            val url = Uri.Builder().scheme("https").authority(instance).path("/oauth/authorize")
                .appendQueryParameter("client_id", credentials.clientId)
                .appendQueryParameter("redirect_uri", REDIRECT_URI)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("scope", scopes)
                .appendQueryParameter("state", state)
                .apply {
                    if (verifier != null) {
                        appendQueryParameter("code_challenge", challengeFor(verifier))
                        appendQueryParameter("code_challenge_method", "S256")
                    }
                }
                .build()
            _state.value = LoginState.OpenBrowser(url)
        } catch (e: MastodonException) {
            _state.value = LoginState.Failed(e.message ?: "Login failed.")
        }
    }

    /** The browser tab was opened; wait for the redirect. */
    fun browserOpened() {
        if (_state.value is LoginState.OpenBrowser) _state.value = LoginState.Working
    }

    fun isRedirect(uri: Uri?): Boolean = uri != null && uri.scheme == REDIRECT_SCHEME && uri.host == REDIRECT_HOST

    /** Handles the redirect back from the browser. */
    suspend fun complete(uri: Uri) {
        val pending = store.pendingLogin ?: return
        store.pendingLogin = null
        val code = uri.getQueryParameter("code")
        when {
            uri.getQueryParameter("state") != pending.state -> {
                _state.value = LoginState.Failed("The login answer didn't match. Please try again.")
                return
            }
            code == null -> {
                // The user tapped "Deny", or the server reported an error.
                _state.value = if (uri.getQueryParameter("error") == "access_denied") {
                    LoginState.Idle
                } else {
                    LoginState.Failed(uri.getQueryParameter("error_description") ?: "The login was cancelled.")
                }
                return
            }
        }
        _state.value = LoginState.Working
        try {
            val token = client.exchangeCode(pending.instance, pending.client, code!!, REDIRECT_URI, pending.codeVerifier)
            val info = client.verifyCredentials(pending.instance, token.accessToken)
            store.save(Account(pending.instance, info.acct, info.displayName, token.accessToken, pending.client))
            _state.value = LoginState.Idle
        } catch (e: MastodonException) {
            // A stale app registration is the most likely cause; register again next time.
            store.forgetClient(pending.instance)
            _state.value = LoginState.Failed(e.message ?: "Login failed.")
        }
    }

    /** The user came back without finishing the login (e.g. closed the browser tab). */
    fun abandoned() {
        if (_state.value == LoginState.Working && store.pendingLogin != null) _state.value = LoginState.Idle
    }

    suspend fun logout() {
        val account = store.account.value ?: return
        store.clearAccount()
        client.revoke(account.instance, account.client, account.accessToken)
    }

    fun dismissError() {
        if (_state.value is LoginState.Failed) _state.value = LoginState.Idle
    }

    private fun randomToken(): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun challengeFor(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    companion object {
        /** Based on the app ID, so the debug and release builds don't catch each other's logins. */
        const val REDIRECT_SCHEME = BuildConfig.APPLICATION_ID
        const val REDIRECT_HOST = "oauth"
        const val REDIRECT_URI = "$REDIRECT_SCHEME://$REDIRECT_HOST"
    }
}
