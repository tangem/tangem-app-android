package com.tangem.features.moneyaccount.main.model

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal sealed interface MoneyAccountRowSheetConfig {

    @Serializable
    data class Activation(
        @SerialName("user_wallet_id") val userWalletId: UserWalletId,
    ) : MoneyAccountRowSheetConfig
}