package io.github.kolyakorruptis.vinodon.mastodon

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** The connected Mastodon account (one in v1). */
class Account(
    val instance: String,
    val acct: String,
    val displayName: String,
    val accessToken: String,
    val client: ClientCredentials,
) {
    /** Full handle, e.g. @someone@mastodon.social. */
    val handle: String get() = "@$acct@$instance"
}

/** A login waiting for the browser to come back; saved so it survives Android killing the app meanwhile. */
class PendingLogin(
    val instance: String,
    val client: ClientCredentials,
    val state: String,
    val codeVerifier: String?,
)

/**
 * Stores the account, the per-server app registrations and a pending login in private
 * preferences. The access token is kept only encrypted ([TokenCipher]).
 */
class AccountStore(context: Context) {

    private val prefs = context.getSharedPreferences("mastodon", Context.MODE_PRIVATE)

    private val _account = MutableStateFlow(loadAccount())
    val account: StateFlow<Account?> = _account.asStateFlow()

    fun save(account: Account) {
        prefs.edit {
            putString(KEY_ACCOUNT, JSONObject()
                .put("instance", account.instance)
                .put("acct", account.acct)
                .put("displayName", account.displayName)
                .put("token", TokenCipher.encrypt(account.accessToken))
                .put("client", clientJson(account.client))
                .toString())
        }
        _account.value = account
    }

    fun clearAccount() {
        prefs.edit { remove(KEY_ACCOUNT) }
        _account.value = null
    }

    /** App registration per server, reused for later logins there. */
    fun client(instance: String): ClientCredentials? =
        prefs.getString(KEY_CLIENT + instance, null)?.let { readClient(JSONObject(it)) }

    fun saveClient(instance: String, client: ClientCredentials) =
        prefs.edit { putString(KEY_CLIENT + instance, clientJson(client).toString()) }

    fun forgetClient(instance: String) = prefs.edit { remove(KEY_CLIENT + instance) }

    var pendingLogin: PendingLogin?
        get() = prefs.getString(KEY_PENDING, null)?.let {
            val json = JSONObject(it)
            PendingLogin(
                instance = json.getString("instance"),
                client = readClient(json.getJSONObject("client")),
                state = json.getString("state"),
                codeVerifier = json.optString("verifier").ifEmpty { null },
            )
        }
        set(value) = prefs.edit {
            if (value == null) {
                remove(KEY_PENDING)
            } else {
                putString(KEY_PENDING, JSONObject()
                    .put("instance", value.instance)
                    .put("client", clientJson(value.client))
                    .put("state", value.state)
                    .put("verifier", value.codeVerifier ?: "")
                    .toString())
            }
        }

    private fun loadAccount(): Account? {
        val json = prefs.getString(KEY_ACCOUNT, null)?.let { JSONObject(it) } ?: return null
        val token = TokenCipher.decrypt(json.getString("token"))
        if (token == null) {
            // The Keystore key is gone (e.g. restored to a new phone): log in again.
            prefs.edit { remove(KEY_ACCOUNT) }
            return null
        }
        return Account(
            instance = json.getString("instance"),
            acct = json.getString("acct"),
            displayName = json.getString("displayName"),
            accessToken = token,
            client = readClient(json.getJSONObject("client")),
        )
    }

    private fun clientJson(c: ClientCredentials) =
        JSONObject().put("id", c.clientId).put("secret", c.clientSecret).put("scopes", c.scopes)

    private fun readClient(json: JSONObject) =
        ClientCredentials(json.getString("id"), json.getString("secret"), json.getString("scopes"))

    private companion object {
        const val KEY_ACCOUNT = "account"
        const val KEY_CLIENT = "client:"
        const val KEY_PENDING = "pending_login"
    }
}
