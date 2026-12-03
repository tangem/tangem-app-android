package com.tangem.datasource.remote

import com.tangem.utils.ProviderSuspend
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request

/** Extension for adding headers [requestHeaders] to every [OkHttpClient] request */
internal fun OkHttpClient.Builder.addHeaders(
    requestHeaders: Map<String, ProviderSuspend<String>>,
): OkHttpClient.Builder {
    return addInterceptor(
        Interceptor { chain -> chain.proceed(chain.request().withConfigHeaders(requestHeaders)) },
    )
}

/**
 * Adds the non-blank config [headers] this request does not set itself, so a header passed to the Retrofit method
 * (e.g. `card_id` of the card being scanned) is not duplicated by the config one.
 */
internal fun Request.withConfigHeaders(headers: Map<String, ProviderSuspend<String>>): Request {
    val builder = newBuilder()

    runBlocking {
        headers.forEach { (name, valueProvider) ->
            if (header(name) != null) return@forEach

            val value = valueProvider()
            if (value.isNotBlank()) builder.addHeader(name = name, value = value)
        }
    }

    return builder.build()
}