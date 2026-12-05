package com.tangem.features.tangempay.card.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.subscribe
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.NavigationBar3ButtonsScrim
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.tangempay.addfunds.TangemPayAddFundsComponent
import com.tangem.features.tangempay.addfunds.va.bank.DefaultTangemPayBankingDetailsErrorComponent
import com.tangem.features.tangempay.card.closure.TangemPayCloseCardComponent
import com.tangem.features.tangempay.card.closure.TangemPayCloseCardConfirmComponent
import com.tangem.features.tangempay.card.closure.TangemPayClosingCard
import com.tangem.features.tangempay.card.pin.TangemPayViewPinComponent
import com.tangem.features.tangempay.card.reissue.TangemPayReissueCardComponent
import com.tangem.features.tangempay.common.userWalletId
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.components.TangemPayBankingDetailsErrorComponent
import com.tangem.features.tangempay.orderCard.impl.TangemPayReissuePlasticCardComponent
import com.tangem.features.tangempay.multichain.choosenetwork.PaymentChooseNetworkComponent
import com.tangem.features.tangempay.multichain.othernetworks.PaymentOtherNetworksComponent
import com.tangem.features.tangempay.multichain.receive.PaymentReceiveComponent
import com.tangem.features.tangempay.support.DefaultPaySupportAddressComponent
import com.tangem.features.tokenreceive.TokenReceiveComponent

internal class TangemPayCardPageScreenComponent(
    private val appComponentContext: AppComponentContext,
    private val params: TangemPayCardPageComponent.Params,
    private val tokenReceiveComponentFactory: TokenReceiveComponent.Factory,
) : AppComponentContext by appComponentContext, ComposableContentComponent {

    private val model: TangemPayCardPageModel = getOrCreateModel(params = params)

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = TangemPayCardNavigation.serializer(),
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    init {
        lifecycle.doOnPause {
            if (bottomSheetSlot.value.child?.configuration is TangemPayCardNavigation.ViewPinCode) {
                model.bottomSheetNavigation.dismiss()
            }
        }
        lifecycle.subscribe(onStart = model::onStart, onStop = model::onStop)
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val cardControllers by model.cardControllersState.collectAsStateWithLifecycle()
        val selectedCardId by model.selectedCardId.collectAsStateWithLifecycle()
        val bottomSheet by bottomSheetSlot.subscribeAsState()

        NavigationBar3ButtonsScrim()
        TangemPayCardPageScreen(
            state = state,
            cardControllers = cardControllers,
            selectedCardId = selectedCardId,
            onCardSelect = model::onCardPageSelected,
            modifier = modifier,
        )
        bottomSheet.child?.instance?.BottomSheet()
    }

    @Suppress("LongMethod")
    private fun bottomSheetChild(
        navigation: TangemPayCardNavigation,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent {
        val context = childByContext(componentContext)
        return when (navigation) {
            is TangemPayCardNavigation.ViewPinCode -> TangemPayViewPinComponent(
                appComponentContext = context,
                params = TangemPayViewPinComponent.Params(
                    walletId = navigation.userWalletId,
                    cardId = navigation.cardId,
                    listener = model,
                ),
            )
            is TangemPayCardNavigation.ReissueCard -> TangemPayReissueCardComponent(
                appComponentContext = context,
                params = TangemPayReissueCardComponent.Params(
                    listener = model,
                    userWalletId = params.initialStatus.userWalletId,
                    card = navigation.card,
                ),
            )
            is TangemPayCardNavigation.ReissuePlasticCard -> TangemPayReissuePlasticCardComponent(
                appComponentContext = context,
                params = TangemPayReissuePlasticCardComponent.Params(
                    userWalletId = navigation.userWalletId,
                    sourceProductInstanceId = navigation.sourceProductInstanceId,
                    onDismiss = model.bottomSheetNavigation::dismiss,
                    onReplaceConfirmed = { deliveryEtaMaxBusinessDays ->
                        model.onReplacePlasticCardConfirmed(
                            sourceProductInstanceId = navigation.sourceProductInstanceId,
                            sourceCardId = navigation.sourceCardId,
                            deliveryEtaMaxBusinessDays = deliveryEtaMaxBusinessDays,
                        )
                    },
                ),
            )
            is TangemPayCardNavigation.CloseCard -> TangemPayCloseCardComponent(
                appComponentContext = context,
                params = TangemPayCloseCardComponent.Params(
                    listener = model,
                    userWalletId = navigation.userWalletId,
                    card = navigation.card,
                ),
            )
            is TangemPayCardNavigation.CloseCardConfirm -> TangemPayCloseCardConfirmComponent(
                appComponentContext = context,
                params = TangemPayCloseCardConfirmComponent.Params(
                    listener = model,
                    card = TangemPayClosingCard(
                        userWalletId = navigation.userWalletId,
                        card = navigation.card,
                        customerId = navigation.customerId,
                        name = navigation.cardName,
                    ),
                    canFreeze = navigation.canFreeze,
                    isOnlyCard = navigation.isOnlyCard,
                ),
            )
            is TangemPayCardNavigation.AddFunds -> TangemPayAddFundsComponent(
                appComponentContext = context,
                params = TangemPayAddFundsComponent.Params(
                    listener = model,
                    walletId = navigation.walletId,
                    cryptoBalance = navigation.cryptoBalance,
                    fiatBalance = navigation.fiatBalance,
                    depositAddress = navigation.depositAddress,
                    cryptoCurrency = navigation.cryptoCurrency,
                    virtualAccountOnramp = navigation.virtualAccountOnramp,
                ),
            )
            is TangemPayCardNavigation.VaBankingDetailsError -> DefaultTangemPayBankingDetailsErrorComponent(
                appComponentContext = context,
                params = TangemPayBankingDetailsErrorComponent.Params(
                    retry = { model.retryBankCredentials(navigation.productInstanceId) },
                    onDismiss = model.bottomSheetNavigation::dismiss,
                    onContactSupport = model::onBankingDetailsSupportClicked,
                ),
            )
            is TangemPayCardNavigation.PaySupportAddress -> DefaultPaySupportAddressComponent(
                appComponentContext = context,
                params = PaySupportAddressComponent.Params(
                    address = navigation.address,
                    sourceId = navigation.sourceId,
                    logsPath = navigation.logsPath,
                ),
                onDismiss = model.bottomSheetNavigation::dismiss,
            )
            is TangemPayCardNavigation.Receive -> tokenReceiveComponentFactory.create(
                context = context,
                params = TokenReceiveComponent.Params(
                    config = navigation.config,
                    onDismiss = model.bottomSheetNavigation::dismiss,
                    isNewScreenAllowed = false,
                ),
            )
            is TangemPayCardNavigation.ChooseNetwork -> PaymentChooseNetworkComponent(
                appComponentContext = context,
                params = PaymentChooseNetworkComponent.Params(
                    walletId = navigation.walletId,
                    listener = model,
                ),
            )
            is TangemPayCardNavigation.OtherNetworks -> PaymentOtherNetworksComponent(
                appComponentContext = context,
                params = PaymentOtherNetworksComponent.Params(
                    onDismiss = model::onOtherNetworksDismiss,
                ),
            )
            is TangemPayCardNavigation.PaymentReceive -> PaymentReceiveComponent(
                appComponentContext = context,
                params = PaymentReceiveComponent.Params(
                    walletId = navigation.walletId,
                    networkRawId = navigation.networkRawId,
                    onDismiss = model.bottomSheetNavigation::dismiss,
                ),
            )
        }
    }
}