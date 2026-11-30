package com.tangem.data.card.attestation

import com.squareup.moshi.Moshi
import com.tangem.core.remote.moshi.NetworkMoshi
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError.HttpException
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.data.card.attestation.models.CardArtworksDTO
import com.tangem.data.card.attestation.models.CardVerificationInfoDTO
import com.tangem.operations.attestation.api.TangemApiResult
import com.tangem.operations.attestation.api.TangemApiService
import com.tangem.operations.attestation.api.models.CardArtworks
import com.tangem.operations.attestation.api.models.CardVerificationInfo
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import javax.inject.Inject

/** Serves the Card SDK's Tangem API calls through the app's session-authenticated client. */
internal class DefaultCardTangemApiService @Inject constructor(
    private val api: CardVerificationApi,
    @NetworkMoshi private val moshi: Moshi,
    private val dispatchers: CoroutineDispatcherProvider,
) : TangemApiService {

    // Artwork links point at a CDN, so they must not get the gateway's API key or session headers
    private val artworkClient by lazy { OkHttpClient() }

    override suspend fun getCardVerificationInfo(
        cardId: String,
        cardPublicKey: String,
    ): TangemApiResult<CardVerificationInfo> {
        return api.getCardVerificationInfo(cardId, cardPublicKey).parse<CardVerificationInfoDTO, CardVerificationInfo> {
            CardVerificationInfo(manufacturerSignature = it.manufacturerSignature, issuerSignature = it.issuerSignature)
        }
    }

    override suspend fun getCardArtworks(cardId: String, cardPublicKey: String): TangemApiResult<CardArtworks> {
        return api.getCardArtworks(cardId, cardPublicKey).parse<CardArtworksDTO, CardArtworks> { dto ->
            CardArtworks(
                imageSmallUrl = dto.imageSmallUrl,
                imageSmallSignature = dto.imageSmallSignature,
                imageLargeUrl = dto.imageLargeUrl,
                imageLargeSignature = dto.imageLargeSignature,
            )
        }
    }

    override suspend fun downloadArtwork(url: String): TangemApiResult<ByteArray> = withContext(dispatchers.io) {
        runSuspendCatching {
            artworkClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val bytes = response.body?.bytes()
                when {
                    !response.isSuccessful -> TangemApiResult.Failure(IllegalStateException("HTTP ${response.code}"))
                    bytes == null || bytes.isEmpty() -> TangemApiResult.NotFound
                    else -> TangemApiResult.Success(bytes)
                }
            }
        }.getOrElse { TangemApiResult.Failure(it) }
    }

    private suspend inline fun <reified DTO : Any, T> ApiResponse<ResponseBody>.parse(
        crossinline convert: (DTO) -> T,
    ): TangemApiResult<T> = withContext(dispatchers.io) {
        when (val response = this@parse) {
            is ApiResponse.Success -> {
                val body = response.data.string()
                if (body.isBlank()) {
                    TangemApiResult.NotFound
                } else {
                    runSuspendCatching { requireNotNull(moshi.adapter(DTO::class.java).fromJson(body)) }
                        .fold(
                            onSuccess = { TangemApiResult.Success(convert(it)) },
                            onFailure = { TangemApiResult.Failure(it) },
                        )
                }
            }
            is ApiResponse.Error -> {
                val cause = response.cause
                if (cause is HttpException && cause.code in NOT_FOUND_CODES) {
                    TangemApiResult.NotFound
                } else {
                    TangemApiResult.Failure(cause)
                }
            }
        }
    }

    private companion object {
        // 204 is a success without a body: an attestation without data must fail, like an empty 200
        val NOT_FOUND_CODES = setOf(Code.FORBIDDEN, Code.NOT_FOUND, Code.NO_CONTENT)
    }
}