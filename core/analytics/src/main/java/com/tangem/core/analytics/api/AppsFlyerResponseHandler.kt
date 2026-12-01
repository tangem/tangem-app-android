package com.tangem.core.analytics.api

/**
 * Learns that AppsFlyer has answered: a deep link result or conversion data, with or without a link, possibly
 * several times per launch. It is called after the answer has been passed to the other AppsFlyer handlers.
 * Implementations are contributed with `@IntoSet`.
 */
interface AppsFlyerResponseHandler {

    fun onResponded()
}