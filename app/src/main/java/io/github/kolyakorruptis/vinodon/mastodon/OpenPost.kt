package io.github.kolyakorruptis.vinodon.mastodon

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import java.net.URLEncoder

/**
 * Opens a post in whichever app accepts its link, or else in the browser. No Mastodon app is
 * named here on purpose: this has to work the same with all of them.
 */
fun openPost(context: Context, url: String, needsLogin: Boolean) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    val intents = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(Intent(view).addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER))
        }
        add(Intent(Intent.ACTION_VIEW, Uri.parse(browserUrl(url, needsLogin))))
    }
    for (intent in intents) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: ActivityNotFoundException) {
            // Try the next one.
        }
    }
    Toast.makeText(context, "No app found to open the post.", Toast.LENGTH_SHORT).show()
}

/**
 * Mastodon answers "not found" for a post that isn't public while the browser is logged out. Its
 * authorize_interaction page asks for the login first and then goes to the post.
 */
internal fun browserUrl(postUrl: String, needsLogin: Boolean): String {
    if (!needsLogin) return postUrl
    val server = Regex("^https://[^/]+").find(postUrl)?.value ?: return postUrl
    return "$server/authorize_interaction?uri=" + URLEncoder.encode(postUrl, "UTF-8")
}
