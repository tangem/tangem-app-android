package com.tangem.features.marketing.impl.model

import com.tangem.features.onramp.deeplink.OnrampDeeplinkTarget
import com.tangem.features.onramp.deeplink.resolveOnrampDeeplinkTarget
import com.tangem.core.navigation.deeplink.DeepLinkScheme
import com.tangem.features.onramp.deeplink.OnrampDeepLinkHandler
import com.tangem.utils.extensions.uriValidate
import java.net.URI
import java.net.URLDecoder

/** How the button of a PSEUDO_PROVIDER / STANDALONE_CTA banner opens its campaign link. */
internal enum class CtaBannerLink {

    /** Routed by the deeplink launcher, as the links of the other banner types are */
    APP_LINK,

    /** An [APP_LINK] that opens the demand survey, so it is hidden once the wallet has answered it */
    CONCIERGE_WAITLIST,

    /** An [APP_LINK] to the Money account onboarding, whose button says Continue or Activate by the account state */
    MONEY_ACCOUNT,

    /**
     * A partner page. Partner names and links are configured on the backend and change without a release, so the page
     * skips the trusted-host check that other banner links go through.
     */
    PARTNER_PAGE,

    /** Nothing on Android opens it, so the banner is not shown rather than offering a button that does nothing */
    UNSUPPORTED,
}

/** Classifies a trimmed [link]. Never throws: malformed input is [CtaBannerLink.UNSUPPORTED]. */
internal fun resolveCtaBannerLink(link: String?): CtaBannerLink {
    val uri = link?.let { runCatching { URI(it) }.getOrNull() } ?: return CtaBannerLink.UNSUPPORTED

    return when (uri.scheme) {
        DeepLinkScheme.Https.scheme -> uri.resolveHttpsLink()
        DeepLinkScheme.Tangem.scheme -> uri.resolveTangemLink()
        else -> CtaBannerLink.UNSUPPORTED
    }
}

// User info is rejected because parsers disagree on where it ends, see ExternalUrlValidator.isUriTrusted
private fun URI.resolveHttpsLink(): CtaBannerLink =
    if (userInfo == null && !host.isNullOrBlank()) CtaBannerLink.PARTNER_PAGE else CtaBannerLink.UNSUPPORTED

private fun URI.resolveTangemLink(): CtaBannerLink {
    // A host with an underscore, e.g. token_chart, is not a valid URI host and is only in the authority
    val routeHost = host ?: rawAuthority

    return when {
        routeHost.isNullOrBlank() -> CtaBannerLink.UNSUPPORTED
        OnrampDeepLinkHandler.canHandle(this) ->
            if (isConciergeWaitlist()) CtaBannerLink.CONCIERGE_WAITLIST else CtaBannerLink.APP_LINK
        routeHost == MONEY_ACCOUNT_HOST -> CtaBannerLink.MONEY_ACCOUNT
        else -> CtaBannerLink.APP_LINK
    }
}

private const val MONEY_ACCOUNT_HOST = "onboard-virtual-account"

private fun URI.isConciergeWaitlist(): Boolean =
    resolveOnrampDeeplinkTarget(queryParams()) == OnrampDeeplinkTarget.ConciergeWaitlist

/** The params `DeepLinkFactory` hands the onramp handler: the first value of each, without malicious symbols */
private fun URI.queryParams(): Map<String, String> = firstQueryValues()
    .filter { (name, value) -> name.uriValidate() && value.uriValidate() }

private fun URI.firstQueryValues(): Map<String, String> = rawQuery.orEmpty()
    .split('&')
    .filter(String::isNotEmpty)
    .mapNotNull { pair ->
        val name = pair.substringBefore('=')
        val value = pair.substringAfter('=', missingDelimiterValue = "")
        runCatching { name.decodeQueryPart() to value.decodeQueryPart() }.getOrNull()
    }
    .distinctBy { (name, _) -> name }
    .toMap()

private fun String.decodeQueryPart(): String = URLDecoder.decode(this, Charsets.UTF_8.name())