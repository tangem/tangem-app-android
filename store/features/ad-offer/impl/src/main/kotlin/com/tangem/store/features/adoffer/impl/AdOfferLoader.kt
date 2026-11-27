package com.tangem.store.features.adoffer.impl

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import coil.request.SuccessResult
import com.squareup.moshi.Moshi
import com.tangem.core.remote.moshi.NetworkMoshi
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.adoffer.AdOfferErrorResponse
import com.tangem.datasource.api.tangemTech.models.adoffer.AdOfferResponse
import com.tangem.utils.SupportedLanguages
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

internal sealed interface AdOfferLoadResult {
    data class Loaded(val offer: AdOffer) : AdOfferLoadResult
    data object Unavailable : AdOfferLoadResult
    data object RetryNextLaunch : AdOfferLoadResult
}

internal class AdOfferLoader @Inject constructor(
    private val tangemTechApi: TangemTechApi,
    private val imagePreloader: ImagePreloader,
    @NetworkMoshi moshi: Moshi,
) {

    private val errorAdapter = moshi.adapter(AdOfferErrorResponse::class.java)

    suspend fun load(key: AdOfferKey): AdOfferLoadResult {
        val language = SupportedLanguages.getCurrentSupportedLanguageCode()

        return when (val response = tangemTechApi.getAdOffer(key = key.value, language = language)) {
            is ApiResponse.Success -> loadOffer(key = key, response = response.data)
            is ApiResponse.Error -> failureResult(key = key, error = response.cause)
        }
    }

    private suspend fun loadOffer(key: AdOfferKey, response: AdOfferResponse): AdOfferLoadResult {
        val title = response.title.trim()
        val subtitle = response.subtitle.trim()
        val isByContract = response.key == key.value && title.isNotEmpty() && subtitle.isNotEmpty()
        if (!isByContract) {
            TangemLogger.e("Ad offer ${key.value} breaks the contract: $response")
            return AdOfferLoadResult.RetryNextLaunch
        }

        val image = loadImage(key = key, url = response.imageUrl) ?: return AdOfferLoadResult.RetryNextLaunch

        val offer = AdOffer(
            key = key,
            title = title,
            subtitle = subtitle,
            disclaimer = response.disclaimer?.trim()?.ifEmpty { null },
            image = image,
        )
        return AdOfferLoadResult.Loaded(offer)
    }

    private suspend fun loadImage(key: AdOfferKey, url: String): Bitmap? {
        val result = imagePreloader.preload(url).job.await()

        val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        if (bitmap == null) {
            TangemLogger.e("Ad offer ${key.value} image failed to load")
        }
        return bitmap
    }

    private fun failureResult(key: AdOfferKey, error: ApiResponseError): AdOfferLoadResult {
        if (error.isOfferUnavailable()) {
            TangemLogger.i("Ad offer ${key.value} is not available")
            return AdOfferLoadResult.Unavailable
        }

        TangemLogger.e("Ad offer ${key.value} failed to load: ${error.reason()}")
        return AdOfferLoadResult.RetryNextLaunch
    }

    // A 404 or 400 without the offers endpoint's own code may come from a gateway, and dropping the key on it
    // would lose the offer for good
    private fun ApiResponseError.isOfferUnavailable(): Boolean {
        if (this !is ApiResponseError.HttpException) return false

        val expectedCode = UNAVAILABLE_CODES[code] ?: return false
        val bodyCode = errorBody?.let { body -> runCatching { errorAdapter.fromJson(body) }.getOrNull() }?.code
        return bodyCode == expectedCode
    }

    // Not the exception itself: an HTTP error carries its whole body, a gateway's HTML page included
    private fun ApiResponseError.reason(): String = when (this) {
        is ApiResponseError.HttpException -> "HTTP ${code.numericCode}"
        is ApiResponseError.UnknownException -> cause.toString()
        is ApiResponseError.NetworkException -> "network"
        is ApiResponseError.TimeoutException -> "timeout"
    }

    private companion object {
        val UNAVAILABLE_CODES = mapOf(
            Code.NOT_FOUND to "offer_not_available",
            Code.BAD_REQUEST to "invalid_request",
        )
    }
}