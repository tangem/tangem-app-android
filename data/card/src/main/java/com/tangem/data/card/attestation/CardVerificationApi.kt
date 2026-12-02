package com.tangem.data.card.attestation

import com.tangem.core.remote.response.ApiResponse
import com.tangem.lib.auth.api.RequiresSessionAuth
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Header

/**
 * Card attestation data for the Card SDK. Bodies come back raw: an empty 200 means the backend has no data for the
 * card and must fail attestation, which a JSON converter would turn into a network error instead.
 */
@RequiresSessionAuth
internal interface CardVerificationApi {

    @GET("card")
    suspend fun getCardVerificationInfo(
        @Header("card_id") cardId: String,
        @Header("card_public_key") cardPublicKey: String,
    ): ApiResponse<ResponseBody>

    @GET("card/artworks")
    suspend fun getCardArtworks(
        @Header("card_id") cardId: String,
        @Header("card_public_key") cardPublicKey: String,
    ): ApiResponse<ResponseBody>
}