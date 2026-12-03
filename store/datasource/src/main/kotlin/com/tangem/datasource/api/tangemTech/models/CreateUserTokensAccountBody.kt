package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class CreateUserTokensAccountBody(
    @SerialName("accountId")
    @Json(name = "accountId")
    val id: Int,
    @SerialName("accountTitle")
    @Json(name = "accountTitle")
    val title: String,
)