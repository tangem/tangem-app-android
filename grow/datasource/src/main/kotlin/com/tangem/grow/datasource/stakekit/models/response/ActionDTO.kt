package com.tangem.grow.datasource.stakekit.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.stakekit.models.response.model.action.StakingActionStatusDTO
import com.tangem.grow.datasource.stakekit.models.response.model.action.StakingActionTypeDTO
import com.tangem.grow.datasource.stakekit.models.response.model.transaction.StakingTransactionDTO
import com.tangem.domain.models.serialization.SerializedIsoDateTime
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class ActionDTO(
    @Json(name = "id")
    val id: String,
    @Json(name = "integrationId")
    val integrationId: String,
    @Json(name = "status")
    val status: StakingActionStatusDTO,
    @Json(name = "type")
    val type: StakingActionTypeDTO,
    @Json(name = "currentStepIndex")
    val currentStepIndex: Int,
    @Json(name = "amount")
    val amount: SerializedBigDecimal,
    @Json(name = "validatorAddress")
    val validatorAddress: String?,
    @Json(name = "validatorAddresses")
    val validatorAddresses: List<String>?,
    @Json(name = "transactions")
    val transactions: List<StakingTransactionDTO>?,
    @Json(name = "createdAt")
    val createdAt: SerializedIsoDateTime,
)