package com.tangem.features.tangempay.component

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.subscribe
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.model.TangemPayAccountsBlockModel
import com.tangem.features.tangempay.ui.tangemPayAccountsBlockItems
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultTangemPayAccountsBlockComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: TangemPayAccountsBlockComponent.Params,
    moneyAccountMainBlockComponentFactory: MoneyAccountRowComponent.Factory,
    paySupportAddressComponentFactory: PaySupportAddressComponent.Factory,
    kycStatusComponentFactory: TangemPayKycStatusComponent.Factory,
) : TangemPayAccountsBlockComponent, AppComponentContext by context {

    private val model: TangemPayAccountsBlockModel = getOrCreateModel(params = params)

    private val moneyAccountComponents = MoneyAccountCurrency.entries.associateWith { currency ->
        moneyAccountMainBlockComponentFactory.create(
            context = child(key = "moneyAccountRow_${currency.name}"),
            params = MoneyAccountRowComponent.Params(currency = currency, callback = model),
        )
    }

    private val paySupportSlot = childSlot(
        source = model.paySupportSlotNavigation,
        serializer = null,
        key = PAY_SUPPORT_SLOT_KEY,
        handleBackButton = true,
        childFactory = { config, componentContext ->
            paySupportAddressComponentFactory.create(
                context = childByContext(componentContext),
                params = config,
                onDismiss = model.paySupportSlotNavigation::dismiss,
            )
        },
    )

    private val kycStatusSlot = childSlot(
        source = model.kycStatusSlotNavigation,
        serializer = null,
        key = KYC_STATUS_SLOT_KEY,
        handleBackButton = true,
        childFactory = { config, componentContext ->
            kycStatusComponentFactory.create(context = childByContext(componentContext), params = config)
        },
    )

    init {
        paySupportSlot.subscribe(lifecycle) { slot -> if (slot.child != null) model.onBottomSheetShown() }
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
            moneyAccountRow = { currency, isGrouped, rowModifier ->
                val moneyAccountComponent = moneyAccountComponents.getValue(currency)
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
        val kycStatusSheet by kycStatusSlot.subscribeAsState()
        kycStatusSheet.child?.instance?.BottomSheet()
        moneyAccountComponents.values.forEach { it.BottomSheet() }
        val paySupportSheet by paySupportSlot.subscribeAsState()
        paySupportSheet.child?.instance?.BottomSheet()
    }

    @AssistedFactory
    interface Factory : TangemPayAccountsBlockComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: TangemPayAccountsBlockComponent.Params,
        ): DefaultTangemPayAccountsBlockComponent
    }

    private companion object {
        const val PAY_SUPPORT_SLOT_KEY = "paySupportSlot"
        const val KYC_STATUS_SLOT_KEY = "kycStatusSlot"
    }
}