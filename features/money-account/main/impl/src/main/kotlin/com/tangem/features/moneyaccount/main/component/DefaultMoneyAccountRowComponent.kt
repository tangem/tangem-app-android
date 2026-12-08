package com.tangem.features.moneyaccount.main.component

import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.subscribe
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.moneyaccount.main.model.MoneyAccountRowModel
import com.tangem.features.moneyaccount.main.model.MoneyAccountRowSheetConfig
import com.tangem.features.moneyaccount.main.ui.MoneyAccountCurrencyRowContent
import com.tangem.features.moneyaccount.main.ui.MoneyAccountMainBlockContent
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultMoneyAccountRowComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: MoneyAccountRowComponent.Params,
    private val moneyAccountActivationComponentFactory: MoneyAccountActivationComponent.Factory,
    private val moneyAccountTermsComponentFactory: MoneyAccountTermsComponent.Factory,
    private val paySupportAddressComponentFactory: PaySupportAddressComponent.Factory,
) : MoneyAccountRowComponent, AppComponentContext by context {

    private val model: MoneyAccountRowModel = getOrCreateModel(params = params)

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = MoneyAccountRowSheetConfig.serializer(),
        handleBackButton = true,
        childFactory = { config, componentContext ->
            when (config) {
                is MoneyAccountRowSheetConfig.Activation -> moneyAccountActivationComponentFactory.create(
                    context = childByContext(componentContext),
                    params = MoneyAccountActivationComponent.Params(
                        userWalletId = config.userWalletId,
                        currency = params.currency,
                        callback = model,
                    ),
                )
                is MoneyAccountRowSheetConfig.AcceptTerms -> moneyAccountTermsComponentFactory.create(
                    context = childByContext(componentContext),
                    params = MoneyAccountTermsComponent.Params(
                        userWalletId = config.userWalletId,
                        orderId = config.orderId,
                        termsDocuments = config.termsDocuments,
                        callback = model,
                    ),
                )
                is MoneyAccountRowSheetConfig.PaySupportAddress -> paySupportAddressComponentFactory.create(
                    context = childByContext(componentContext),
                    params = PaySupportAddressComponent.Params(
                        address = config.address,
                        sourceId = config.sourceId,
                        logsPath = config.logsPath,
                    ),
                    onDismiss = model.bottomSheetNavigation::dismiss,
                )
            }
        },
    )

    init {
        bottomSheetSlot.subscribe(lifecycle) { slot -> if (slot.child != null) model.onBottomSheetShown() }
    }

    @Composable
    override fun Row(userWalletId: UserWalletId, isBalanceHidden: Boolean, modifier: Modifier) {
        RowContent(
            userWalletId = userWalletId,
            isBalanceHidden = isBalanceHidden,
            isGrouped = false,
            modifier = modifier.animateContentSize(),
        )
    }

    @Composable
    override fun GroupedRow(userWalletId: UserWalletId, isBalanceHidden: Boolean, modifier: Modifier) {
        RowContent(
            userWalletId = userWalletId,
            isBalanceHidden = isBalanceHidden,
            isGrouped = true,
            modifier = modifier,
        )
    }

    @Composable
    private fun RowContent(
        userWalletId: UserWalletId,
        isBalanceHidden: Boolean,
        isGrouped: Boolean,
        modifier: Modifier = Modifier,
    ) {
        if (model.isCurrencyRowEnabled) {
            val state by model.currencyRowState(userWalletId).collectAsStateWithLifecycle()
            MoneyAccountCurrencyRowContent(
                state = state,
                isBalanceHidden = isBalanceHidden,
                isGrouped = isGrouped,
                modifier = modifier,
            )
        } else {
            val state by model.state(userWalletId).collectAsStateWithLifecycle()
            MoneyAccountMainBlockContent(
                state = state,
                isBalanceHidden = isBalanceHidden,
                isGrouped = isGrouped,
                modifier = modifier,
            )
        }
    }

    @Composable
    override fun BottomSheet() {
        val slot by bottomSheetSlot.subscribeAsState()
        slot.child?.instance?.BottomSheet()
    }

    @AssistedFactory
    interface Factory : MoneyAccountRowComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: MoneyAccountRowComponent.Params,
        ): DefaultMoneyAccountRowComponent
    }
}