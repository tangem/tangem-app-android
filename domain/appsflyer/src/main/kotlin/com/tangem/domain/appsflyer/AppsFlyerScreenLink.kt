package com.tangem.domain.appsflyer

/**
 * A `tangem://` link to an app screen carried by a OneLink `deep_link_value`.
 *
 * Anyone can assemble a OneLink with any `deep_link_value`, and a tap on it opens the app without a system prompt,
 * so only view-only screens are allowed.
 */
object AppsFlyerScreenLink {

    val ALLOWED_HOSTS: Set<String> = setOf("token_chart", "token_exchanges", "markets", "news")

    private val LINK_REGEX = Regex(
        pattern = "tangem://(${ALLOWED_HOSTS.joinToString(separator = "|") { Regex.escape(it) }})(\\?[^#\\s]*)?",
        option = RegexOption.IGNORE_CASE,
    )

    /**
     * Returns the link with its scheme and host in lower case, the way deep link keys are matched, or `null` when
     * [deepLinkValue] is not an allowed link: a path, a port, user info and a fragment are rejected.
     */
    fun parse(deepLinkValue: String?): String? {
        val (host, query) = deepLinkValue?.let(LINK_REGEX::matchEntire)?.destructured ?: return null

        return "tangem://${host.lowercase()}$query"
    }
}