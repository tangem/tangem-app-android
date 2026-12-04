package com.tangem.spend.datasource.tangempay.models.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AccountIssueTermsRequest(
    @SerialName("document_ids") val documentIds: List<String>,
)