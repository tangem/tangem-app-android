package com.tangem.features.moneyaccount.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.essenty.lifecycle.subscribe
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.moneyaccount.details.addfunds.options.MoneyAccountAddFundsOptionsComponent
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsComponent
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.components.TangemPayBankingDetailsErrorComponent
import com.tangem.features.tangempay.components.TangemPayPendingWithdrawalsComponent
import com.tangem.features.tokenreceive.TokenReceiveComponent
import com.tangem.features.txhistory.component.TxHistoryComponent
import com.tangem.features.yield.supply.api.YieldSupplyComponent
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach

@Suppress("LongParameterList")
internal class MoneyAccountDetailsScreenComponent(
    appComponentContext: AppComponentContext,
    private val params: MoneyAccountDetailsComponent.Params,
    txHistoryComponentFactory: TxHistoryComponent.Factory,
    private val tokenReceiveComponentFactory: TokenReceiveComponent.Factory,
    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private val bankingDetailsErrorComponentFactory: TangemPayBankingDetailsErrorComponent.Factory,
    private val paySupportAddressComponentFactory: PaySupportAddressComponent.Factory,
    yieldSupplyComponentFactory: YieldSupplyComponent.Factory,
    pendingWithdrawalsComponentFactory: TangemPayPendingWithdrawalsComponent.Factory,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val model: MoneyAccountDetailsModel = getOrCreateModel(params = params)

    private val txHistorySlotNavigation = SlotNavigation<CryptoCurrency.Token>()

    private val txHistorySlot = childSlot(
        key = "txHistorySlot",
        source = txHistorySlotNavigation,
        serializer = null,
        childFactory = { currency, ctx ->
            txHistoryComponentFactory.create(
                context = childByContext(ctx),
                params = TxHistoryComponent.Params(
                    userWalletId = params.userWalletId,
                    currency = currency,
                    openExplorer = model::onExploreClick,
                    onTransactionClick = model::onTransactionClick,
                    shouldUseCacheWhenOffline = true,
                ),
            )
        },
    )

    private val yieldSupplySlotNavigation = SlotNavigation<CryptoCurrency.Token>()

    private val yieldSupplySlot = childSlot(
        key = "yieldSupplySlot",
        source = yieldSupplySlotNavigation,
        serializer = null,
        childFactory = { currency, ctx ->
            yieldSupplyComponentFactory.create(
                context = childByContext(ctx),
                params = YieldSupplyComponent.Params(
                    userWalletId = params.userWalletId,
                    cryptoCurrency = currency,
                    account = AccountKind.Money,
                ),
            )
        },
    )

    private val pendingWithdrawalsSlotNavigation = SlotNavigation<String>()

    private val pendingWithdrawalsSlot = childSlot(
        key = "pendingWithdrawalsSlot",
        source = pendingWithdrawalsSlotNavigation,
        serializer = null,
        childFactory = { productInstanceId, ctx ->
            pendingWithdrawalsComponentFactory.create(
                context = childByContext(ctx),
                params = TangemPayPendingWithdrawalsComponent.Params(
                    userWalletId = params.userWalletId,
                    productInstanceId = productInstanceId,
                    refreshRequests = model.pendingWithdrawalsRefreshes,
                    callback = model,
                ),
            )
        },
    )

    private val bottomSheetSlot = childSlot(
        key = "bottomSheetSlot",
        source = model.bottomSheetNavigation,
        serializer = MoneyAccountDetailsNavigation.serializer(),
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    init {
        lifecycle.subscribe(onStart = model::onStart)
        model.uiState
            .mapNotNull { state -> state.txHistoryCurrency }
            .distinctUntilChanged()
            .onEach { currency -> txHistorySlotNavigation.activate(currency) }
            .launchIn(componentScope)

        model.uiState
            .mapNotNull { state -> state.yieldSupplyCurrency }
            .distinctUntilChanged()
            .onEach { currency -> yieldSupplySlotNavigation.activate(currency) }
            .launchIn(componentScope)

        model.uiState
            .mapNotNull { state -> state.pendingWithdrawalsProductInstanceId }
            .distinctUntilChanged()
            .onEach { productInstanceId -> pendingWithdrawalsSlotNavigation.activate(productInstanceId) }
            .launchIn(componentScope)
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val txHistorySlotState by txHistorySlot.subscribeAsState()
        val bottomSheet by bottomSheetSlot.subscribeAsState()
        val yieldSupplySlotState by yieldSupplySlot.subscribeAsState()
        val pendingWithdrawalsSlotState by pendingWithdrawalsSlot.subscribeAsState()
        val txHistoryComponent = txHistorySlotState.child?.instance
        MoneyAccountDetailsScreen(
            state = state,
            txHistoryComponent = txHistoryComponent,
            yieldSupplyComponent = yieldSupplySlotState.child?.instance,
            pendingWithdrawalsComponent = pendingWithdrawalsSlotState.child?.instance,
            modifier = modifier,
        )
        txHistoryComponent?.Content(modifier)
        bottomSheet.child?.instance?.BottomSheet()
    }

    private fun bottomSheetChild(
        navigation: MoneyAccountDetailsNavigation,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent {
        val context = childByContext(componentContext)
        return when (navigation) {
            is MoneyAccountDetailsNavigation.AddFundsOptions -> MoneyAccountAddFundsOptionsComponent(
                appComponentContext = context,
                params = MoneyAccountAddFundsOptionsComponent.Params(
                    userWalletId = params.userWalletId,
                    depositAddress = navigation.depositAddress,
                    product = navigation.product,
                    listener = model,
                ),
            )
            is MoneyAccountDetailsNavigation.Receive -> tokenReceiveComponentFactory.create(
                context = context,
                params = TokenReceiveComponent.Params(
                    config = navigation.config,
                    onDismiss = model.bottomSheetNavigation::dismiss,
                ),
            )
            MoneyAccountDetailsNavigation.BankDetailsError -> bankingDetailsErrorComponentFactory.create(
                context = context,
                params = TangemPayBankingDetailsErrorComponent.Params(
                    retry = model::retryBankCredentials,
                    onDismiss = model.bottomSheetNavigation::dismiss,
                    onContactSupport = model::onBankDetailsSupportClick,
                ),
            )
            is MoneyAccountDetailsNavigation.PaySupportAddress -> paySupportAddressComponentFactory.create(
                context = context,
                params = PaySupportAddressComponent.Params(
                    address = navigation.address,
                    sourceId = navigation.sourceId,
                    logsPath = navigation.logsPath,
                ),
                onDismiss = model.bottomSheetNavigation::dismiss,
            )
        }
    }
}