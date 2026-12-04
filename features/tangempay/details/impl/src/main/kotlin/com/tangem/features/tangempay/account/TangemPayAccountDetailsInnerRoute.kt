package com.tangem.features.tangempay.account

import com.tangem.core.navigation.Route
import com.tangem.domain.models.account.TangemPayTariffPlanState
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.features.tangempay.orderCard.api.TangemPayOrderCardIntent
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.serialization.Serializable

@Serializable
internal sealed class TangemPayAccountDetailsInnerRoute : Route {
    @Serializable
    data object AccountDetails : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data class CardDetails(
        val cardId: String,
        val shouldOpenActivation: Boolean = false,
    ) : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data class AddToWallet(val card: TangemPayCard) : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data class CurrentPlan(
        val tariffPlan: TangemPayTariffPlanState,
    ) : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data object SelectPlan : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data object BankTransferOnrampOnboarding : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data class BankTransferOnrampDetails(
        @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
        val bankCredentials: BankCredentials? = null,
    ) : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data object Cashback : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data class OrderCard(
        val intent: TangemPayOrderCardIntent = TangemPayOrderCardIntent.Issue,
    ) : TangemPayAccountDetailsInnerRoute()

    @Serializable
    data object WithdrawHub : TangemPayAccountDetailsInnerRoute()
}