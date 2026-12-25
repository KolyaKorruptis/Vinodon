package io.github.kolyakorruptis.vinodon.mastodon

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast

/**
 * Opens a post in whichever app accepts its link, or else in the browser. No Mastodon app is
 * named here on purpose: this has to work the same with all of them.
 */
fun openPost(context: Context, url: String, needsLogin: Boolean) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        context.tryStart(Intent(view).addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER))
    ) return
    if (!context.tryStart(Intent(Intent.ACTION_VIEW, Uri.parse(browserUrl(url, needsLogin))))) {
        Toast.makeText(context, "No app found to open the post.", Toast.LENGTH_SHORT).show()
    } else if (needsLogin) {
        Toast.makeText(context, "Post not found? Log in to Mastodon in your browser first.", Toast.LENGTH_LONG).show()
    }
}

private fun Context.tryStart(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
}

/**
 * The post's page in Mastodon's web app, for posts that aren't public. Unlike the post's own link it
 * also loads while the browser is logged out, and after logging in from there Mastodon returns to it.
 * (authorize_interaction can't be used: it asks for the login, but then finds public posts only.)
 * Links in another form, from other server software, stay as they are.
 */
internal fun browserUrl(postUrl: String, needsLogin: Boolean): String {
    if (!needsLogin) return postUrl
    val (server, id) = Regex("^(https://[^/]+)/@[^/]+/([0-9]+)$").find(postUrl)?.destructured ?: return postUrl
    return "$server/statuses/$id"
}
