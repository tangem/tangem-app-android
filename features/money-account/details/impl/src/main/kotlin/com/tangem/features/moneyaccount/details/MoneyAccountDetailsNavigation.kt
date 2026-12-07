package com.tangem.features.moneyaccount.details

import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.serialization.Serializable

@Serializable
internal sealed class MoneyAccountDetailsNavigation {

    @Serializable
    data class AddFundsOptions(
        val depositAddress: String?,
        val product: TangemPayProduct,
    ) : MoneyAccountDetailsNavigation()

    @Serializable
    data class Receive(val config: TokenReceiveConfig) : MoneyAccountDetailsNavigation()

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    @Serializable
    data object BankDetailsError : MoneyAccountDetailsNavigation()

    @Serializable
    data class PaySupportAddress(
        val address: String,
        val sourceId: String,
        val logsPath: String?,
    ) : MoneyAccountDetailsNavigation()
}