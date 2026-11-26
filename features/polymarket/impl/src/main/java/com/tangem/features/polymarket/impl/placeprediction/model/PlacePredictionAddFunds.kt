package com.tangem.features.polymarket.impl.placeprediction.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.polymarket.impl.common.funding.PredictionFundingRequisites
import com.tangem.features.polymarket.impl.common.funding.RequisitesState
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketAddFundsComponent
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketFundingSheetConfig
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketReceiveSheetFactory
import com.tangem.features.polymarket.impl.main.addfunds.dismissIfShown
import com.tangem.features.polymarket.impl.placeprediction.entity.TradingPermissionUM
import com.tangem.features.swap.SwapFeatureEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

internal class PlacePredictionAddFunds(
    private val userWalletId: UserWalletId,
    private val activeStatus: StateFlow<PredictionAccountStatusValue.Active?>,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val receiveSheetFactory: PolymarketReceiveSheetFactory,
    private val requisites: PredictionFundingRequisites,
) : PolymarketAddFundsComponent.ModelCallback {

    val navigation = SlotNavigation<PolymarketFundingSheetConfig>()

    fun isEnabled(permission: Flow<TradingPermissionUM?>): Flow<Boolean> = combine(
        flow = activeStatus,
        flow2 = requisites.state,
        flow3 = permission,
        transform = ::canAddFunds,
    ).distinctUntilChanged()

    fun prefetch() {
        requisites.prefetchOnce()
    }

    fun retryIfFailed() {
        requisites.retryIfFailed()
    }

    fun onAddFundsClick() {
        if (requisites.state.value is RequisitesState.Ready) openAddFunds()
    }

    override fun onSwapClick() {
        val collateral = activeStatus.value?.cryptoCurrencyStatus?.currency ?: return
        navigation.dismiss()
        router.push(
            SwapFeatureEntry(
                userWalletId = userWalletId,
                fromCryptoCurrency = collateral,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.TO,
                screenSource = AnalyticsParam.ScreensSources.Predictions.value,
                accountFlow = SwapFeatureEntry.AccountFlow.PredictionTopUp,
            ),
        )
    }

    override fun onReceiveClick() {
        val collateral = activeStatus.value?.cryptoCurrencyStatus?.currency ?: return
        val ready = requisites.ready ?: return

        navigation.activate(
            receiveSheetFactory.create(collateral = collateral, userWalletId = userWalletId, requisites = ready),
        )
    }

    override fun onDismissAddFunds() {
        navigation.dismissIfShown(PolymarketFundingSheetConfig.AddFunds)
    }

    private fun openAddFunds() {
        if (activeStatus.value?.cryptoCurrencyStatus == null) {
            messageSender.send(SnackbarMessage(message = resourceReference(R.string.common_unknown_error)))
            return
        }

        navigation.activate(PolymarketFundingSheetConfig.AddFunds)
    }

    private fun canAddFunds(
        status: PredictionAccountStatusValue.Active?,
        requisites: RequisitesState,
        permission: TradingPermissionUM?,
    ): Boolean = permission != null && permission != TradingPermissionUM.Restricted && when (requisites) {
        RequisitesState.Loading,
        RequisitesState.Failed,
        -> false
        is RequisitesState.Ready -> status?.cryptoCurrencyStatus != null
    }
}