package com.tangem.features.tangempay.component

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.value.subscribe
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.features.tangempay.component.kyc.KycRejectedComponent
import com.tangem.features.tangempay.model.TangemPayAccountsBlockModel
import com.tangem.features.tangempay.model.TangemPayAccountsBlockSheetConfig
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

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = TangemPayAccountsBlockSheetConfig.serializer(),
        handleBackButton = true,
        childFactory = { config, componentContext ->
            when (config) {
                is TangemPayAccountsBlockSheetConfig.KycRejected -> KycRejectedComponent(
                    appComponentContext = childByContext(componentContext),
                    params = KycRejectedComponent.Params(
                        walletId = config.userWalletId,
                        customerId = config.customerId,
                        callback = model,
                    ),
                )
            }
        },
    )

    init {
        bottomSheetSlot.subscribe(lifecycle) { slot -> if (slot.child != null) model.onBottomSheetShown() }
    }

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
        val slot by bottomSheetSlot.subscribeAsState()
        slot.child?.instance?.BottomSheet()
        moneyAccountComponent.BottomSheet()
    }

    @AssistedFactory
    interface Factory : TangemPayAccountsBlockComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: TangemPayAccountsBlockComponent.Params,
        ): DefaultTangemPayAccountsBlockComponent
    }
}