package de.kjell.zencompanion.util

import java.net.IDN
import java.net.URI

private val webAddress = Regex("^(https?)://([^/?#]+)(.*)$", RegexOption.IGNORE_CASE)

/**
 * [text] as a `URI`, for the addresses a browser opens and `java.net.URI`
 * refuses: a Unicode domain (`bücher.de`, read in its punycode form) and
 * characters a page leaves bare in its address (`|`, `{`). iOS's Foundation
 * reads both on its own. Null when it is no address.
 */
internal fun webUri(text: String): URI? {
    val trimmed = text.trim()
    val plain = runCatching { URI(trimmed) }.getOrNull()
    if (plain != null && (plain.host != null || plain.scheme?.lowercase() !in setOf("http", "https"))) return plain
    // A sentence that starts with an address is not one.
    if (trimmed.any { it.isWhitespace() }) return null
    val (scheme, authority, rest) = webAddress.find(trimmed)?.destructured ?: return null
    val hostAndPort = authority.substringAfterLast('@')
    val port = hostAndPort.substringAfterLast(':', "")
    if (port.any { it !in '0'..'9' }) return null
    val host = runCatching { IDN.toASCII(hostAndPort.substringBeforeLast(':')) }.getOrNull()
    if (host.isNullOrEmpty()) return null
    val address = StringBuilder("$scheme://$host")
    if (port.isNotEmpty()) address.append(':').append(port)
    rest.forEach { if (it in REFUSED) address.append("%%%02X".format(it.code)) else address.append(it) }
    return runCatching { URI(address.toString()) }.getOrNull()?.takeIf { it.host != null }
}

/** Left bare in addresses by browsers, never by `java.net.URI`. */
private const val REFUSED = "|{}^`\"<>\\[]"
