package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
@Suppress("BooleanPropertyNaming")
data class CreateUserNetworkAccountResponse(
    @Json(name = "status") val status: Boolean,
    @Json(name = "data") val data: AccountCreated,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class AccountCreated(
        @Json(name = "accountId") val accountId: String,
        @Json(name = "walletPublicKey") val walletPublicKey: String,
    )
}