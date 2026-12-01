package com.tangem.datasource.api.tangemTech.models.account

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class GetWalletArchivedAccountsResponse(
    @SerialName("archivedAccounts") @Json(name = "archivedAccounts") val accounts: List<WalletAccountDTO>,
)