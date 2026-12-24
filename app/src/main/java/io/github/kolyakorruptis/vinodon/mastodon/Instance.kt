package io.github.kolyakorruptis.vinodon.mastodon

/**
 * Turns what people type for their server into a bare host name, e.g.
 * "https://Mastodon.Social/" → "mastodon.social", "@me@chaos.social" → "chaos.social".
 * Returns null if nothing usable is left.
 */
fun normalizeInstance(input: String): String? {
    var s = input.trim().lowercase()
    s = s.removePrefix("https://").removePrefix("http://")
    // Drop any path, query or fragment first: a profile URL has an @ in its path.
    s = s.substringBefore('/').substringBefore('?').substringBefore('#')
    // A full handle (@user@host or user@host): the host is after the last @.
    s = s.substringAfterLast('@')
    if (s.isEmpty() || !s.contains('.') || s.startsWith('.') || s.endsWith('.')) return null
    if (!s.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == ':' }) return null
    return s
}
