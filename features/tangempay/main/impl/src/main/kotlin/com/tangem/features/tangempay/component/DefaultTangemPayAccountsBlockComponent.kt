package com.tangem.features.tangempay.component

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.message.modal.MessageModal
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.features.tangempay.model.TangemPayAccountsBlockModel
import com.tangem.features.tangempay.ui.tangemPayAccountsBlockItems
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultTangemPayAccountsBlockComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: TangemPayAccountsBlockComponent.Params,
    moneyAccountMainBlockComponentFactory: MoneyAccountRowComponent.Factory,
) : TangemPayAccountsBlockComponent, AppComponentContext by context {

    private val model: TangemPayAccountsBlockModel = getOrCreateModel(params = params)

    private val moneyAccountComponent = moneyAccountMainBlockComponentFactory.create(
        context = child(key = "moneyAccountMainBlock"),
        params = MoneyAccountRowComponent.Params(callback = model),
    )

    override fun LazyListScope.tangemPayAccountsBlock(
        userWalletId: UserWalletId,
        isBalanceHidden: Boolean,
        modifier: Modifier,
    ) {
        tangemPayAccountsBlockItems(
            state = model.state(userWalletId),
            isBalanceHidden = isBalanceHidden,
            modifier = modifier,
            moneyAccountRow = { isGrouped, rowModifier ->
                if (isGrouped) {
                    moneyAccountComponent.GroupedRow(
                        userWalletId = userWalletId,
                        isBalanceHidden = isBalanceHidden,
                        modifier = rowModifier,
                    )
                } else {
                    moneyAccountComponent.Row(
                        userWalletId = userWalletId,
                        isBalanceHidden = isBalanceHidden,
                        modifier = rowModifier,
                    )
                }
            },
        )
    }

    @Composable
    override fun BottomSheets() {
        val kycRejectedModal by model.kycRejectedModal.collectAsStateWithLifecycle()
        kycRejectedModal?.let { state ->
            MessageModal(state = state, onDismissRequest = model::onKycRejectedDismiss)
        }
        moneyAccountComponent.BottomSheet()
    }

    override fun showVerificationStatus(userWalletId: UserWalletId) {
        model.onKycProgressClicked(userWalletId)
    }

    override fun showVerificationRejected(userWalletId: UserWalletId, customerId: String) {
        model.onKycRejectedClicked(userWalletId, customerId)
    }

    @AssistedFactory
    interface Factory : TangemPayAccountsBlockComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: TangemPayAccountsBlockComponent.Params,
        ): DefaultTangemPayAccountsBlockComponent
    }
}