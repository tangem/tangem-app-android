package com.tangem.core.analytics.api

/**
 * Receives the params of every AppsFlyer link: each one resolved through Unified Deep Linking and, on the first
 * launch, the deferred one from the install conversion data. A deferred click arrives both ways, in either order.
 * Implementations are contributed with `@IntoSet`.
 */
interface AppsFlyerLinkParamsHandler {

    fun handle(deepLink: AppsFlyerDeepLink)
}