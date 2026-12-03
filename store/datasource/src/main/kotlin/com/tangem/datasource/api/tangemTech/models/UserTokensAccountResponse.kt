package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class UserTokensAccountResponse(
    @SerialName("accountId")
    @Json(name = "accountId")
    val id: Int,
    @SerialName("accountTitle")
    @Json(name = "accountTitle")
    val title: String,
    @SerialName("archived")
    @Json(name = "archived")
    val isArchived: Boolean,
    @Json(name = "tokensCount")
    val tokensCount: Int? = null,
    @Json(name = "tokens")
    val tokens: List<UserTokensResponse.Token>? = null,
)