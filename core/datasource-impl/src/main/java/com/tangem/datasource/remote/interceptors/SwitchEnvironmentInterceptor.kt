package com.tangem.datasource.remote.interceptors

import com.tangem.core.remote.config.ApiConfig
import com.tangem.core.remote.config.managers.ApiConfigsManager
import com.tangem.datasource.remote.withConfigHeaders
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import okio.IOException

/**
 * Switch api environment [Interceptor]
 *
 * @property id                api config id [ApiConfig.ID]
 * @property baseUrls          base urls for all api config environments
 * @property apiConfigsManager api configs manager
 *
[REDACTED_AUTHOR]
 */
internal class SwitchEnvironmentInterceptor(
    private val id: ApiConfig.ID,
    private val baseUrls: Set<String>,
    private val apiConfigsManager: ApiConfigsManager,
) : Interceptor {

    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val environmentConfig = apiConfigsManager.getEnvironmentConfig(id)

        val adjusted = request.newBuilder()
            .url(url = request.url.adjustBaseUrl(environmentConfig.baseUrl))
            .build()
            .withConfigHeaders(headers = environmentConfig.headers)

        return chain.proceed(adjusted)
    }

    private fun HttpUrl.adjustBaseUrl(newBaseUrl: String): HttpUrl {
        val currentUrl = this.toString()
        val currentBaseUrl = baseUrls.first { currentUrl.contains(it) }

        return currentUrl
            .replace(oldValue = currentBaseUrl, newValue = newBaseUrl)
            .toHttpUrl()
    }
}