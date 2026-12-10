package com.tangem.store.datasource.jointaccount.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/** @property feeRecipientAddress the treasury every `SafeTx` of a joint account names as `refundReceiver`, lowercase */
@Serializable
@JsonClass(generateAdapter = true)
data class JointFeeRecipientDto(
    @Json(name = "feeRecipientAddress") val feeRecipientAddress: String,
)