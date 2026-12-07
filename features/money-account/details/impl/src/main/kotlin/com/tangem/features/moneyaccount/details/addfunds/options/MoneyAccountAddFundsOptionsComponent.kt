package com.tangem.features.moneyaccount.details.addfunds.options

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.utils.annotations.RemoveWithToggle

internal class MoneyAccountAddFundsOptionsComponent(
    appComponentContext: AppComponentContext,
    params: Params,
) : ComposableBottomSheetComponent, AppComponentContext by appComponentContext {

    private val model: MoneyAccountAddFundsOptionsModel = getOrCreateModel(params = params)

    override fun dismiss() {
        model.onDismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()
        MoneyAccountAddFundsOptionsBottomSheet(state = state, onDismiss = model::onDismiss)
    }

    data class Params(
        val userWalletId: UserWalletId,
        val depositAddress: String?,
        val product: TangemPayProduct,
        val listener: MoneyAccountAddFundsOptionsListener,
    )
}

internal interface MoneyAccountAddFundsOptionsListener {
    fun onSwapClick()
    fun onReceiveClick(depositAddress: String)
    fun onBankDetailsClick(product: TangemPayProduct)

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    fun onBankDetailsLoaded(bankCredentials: List<BankCredentials>)

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    fun onBankingDetailsLoadFailed()

    fun onDismissAddFunds()
}