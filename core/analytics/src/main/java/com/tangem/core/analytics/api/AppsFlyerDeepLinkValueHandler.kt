package com.tangem.core.analytics.api

/**
 * Takes an AppsFlyer `deep_link_value` that none of the app's own deep link targets matched. Implementations are
 * contributed with `@IntoSet`; returning true marks the link as handled.
 */
interface AppsFlyerDeepLinkValueHandler {

    fun handle(deepLinkValue: String): Boolean
}