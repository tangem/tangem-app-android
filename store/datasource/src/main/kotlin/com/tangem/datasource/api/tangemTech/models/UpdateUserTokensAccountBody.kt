package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class UpdateUserTokensAccountBody(
    @SerialName("accountTitle")
    @Json(name = "accountTitle")
    val title: String,
)