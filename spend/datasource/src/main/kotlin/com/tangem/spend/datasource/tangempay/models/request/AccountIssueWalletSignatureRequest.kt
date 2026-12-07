package com.tangem.spend.datasource.tangempay.models.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AccountIssueWalletSignatureRequest(
    @SerialName("message") val message: String,
    @SerialName("signature") val signature: String,
)