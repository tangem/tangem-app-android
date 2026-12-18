package com.tangem.features.tangempay.withdraw.bank.preview

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderResult
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpTransfer
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.ResumeState
import com.tangem.features.tangempay.withdraw.bank.preview.completion.NewRecipientListener
import com.tangem.features.tangempay.withdraw.bank.preview.model.TangemPayBankWithdrawPreviewModel
import com.tangem.features.tangempay.withdraw.bank.preview.ui.TangemPayBankWithdrawPreviewScreen
import kotlinx.coroutines.flow.StateFlow
import java.math.BigDecimal

internal class TangemPayBankWithdrawPreviewComponent(
    appComponentContext: AppComponentContext,
    params: Params,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val model: TangemPayBankWithdrawPreviewModel = getOrCreateModel(params = params)

    init {
        lifecycle.doOnResume { model.onScreenVisibilityChanged(isVisible = true) }
        lifecycle.doOnPause { model.onScreenVisibilityChanged(isVisible = false) }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        BackHandler(onBack = state.onBackClick)
        TangemPayBankWithdrawPreviewScreen(state = state, modifier = modifier)
    }

    data class Params(
        val sourceAccount: BankWithdrawSourceAccount,
        val draft: StateFlow<BankWithdrawDraft>,
        val resumeState: StateFlow<ResumeState>,
        val isSuccessShown: StateFlow<Boolean>,
        val onOrderCreated: (BankOfframpOrderResult) -> Unit,
        val onTransferSent: (BankOfframpTransfer) -> Unit,
        val onDestinationChanged: (OfframpDestination) -> Unit,
        val onNetworkFeeChanged: (BigDecimal) -> Unit,
        val newRecipientListener: NewRecipientListener,
        val onQuoteShown: (BankOfframpQuote) -> Unit,
        val onCompleted: () -> Unit,
        val onTransferOutcomeUnknown: () -> Unit,
        val onCloseFlow: () -> Unit,
        val callback: ModelCallback,
    ) {
        val userWalletId: UserWalletId get() = sourceAccount.userWalletId
    }

    interface ModelCallback {
        fun onSendAttempted(draft: BankWithdrawDraft)
    }
}