package com.tangem.features.tangempay.model

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal sealed interface TangemPayAccountsBlockSheetConfig {

    @Serializable
    data class KycRejected(
        @SerialName("user_wallet_id") val userWalletId: UserWalletId,
        @SerialName("customer_id") val customerId: String,
    ) : TangemPayAccountsBlockSheetConfig
}