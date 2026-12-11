package com.tangem.features.moneyaccount.details

import com.tangem.core.navigation.Route
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.serialization.Serializable

@Serializable
internal sealed class MoneyAccountDetailsRoute : Route {

    @Serializable
    data object Details : MoneyAccountDetailsRoute()

    @Serializable
    data class BankDetails(
        @RemoveWithToggle(
            toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED",
            description = "Drop bankCredentials",
        )
        val bankCredentials: List<BankCredentials>? = null,
        val product: TangemPayProduct = TangemPayProduct.BANKING_ACCOUNT,
    ) : MoneyAccountDetailsRoute()

    @Serializable
    data class WithdrawHub(
        val productInstanceId: String?,
        val resumeOrderId: String? = null,
        val rejectedOrderId: String? = null,
    ) : MoneyAccountDetailsRoute()
}