package com.tangem.feature.wallet.child.wallet

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ExperimentalDecomposeApi
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.subscribe
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.bottomsheets.state.BottomSheetState
import com.tangem.core.ui.components.haze.hazeEffectTangem
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.ComposableDialogComponent
import com.tangem.core.ui.extensions.trackUserInteraction
import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.domain.tokens.model.details.TokenAction
import com.tangem.feature.referral.api.ReferralMainButtonComponent
import com.tangem.feature.wallet.child.managetokens.AddAndManageBottomSheetComponent
import com.tangem.feature.wallet.child.organizetokens.OrganizeTokensComponent
import com.tangem.feature.wallet.child.tokenActions.DefaultTokenActionsComponent
import com.tangem.feature.wallet.child.tokenActions.TokenActionsComponent
import com.tangem.feature.wallet.child.wallet.model.WalletModel
import com.tangem.feature.wallet.navigation.WalletRoute
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletDialogConfig
import com.tangem.feature.wallet.presentation.wallet.ui.WalletScreen
import com.tangem.feature.wallet.presentation.wallet.ui.components.ShtorkaSheetHeaderHeight
import com.tangem.feature.wallet.presentation.wallet.ui.components.tangempay.KycRejectedComponent
import com.tangem.feature.walletsettings.component.RenameWalletComponent
import com.tangem.features.biometry.AskBiometryComponent
import com.tangem.features.commonfeatures.api.managefunds.ManageFundsComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.feed.v2.FeedV2Component
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry
import com.tangem.features.promobanners.api.PromoBannersBlockComponent
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.pushnotifications.api.PushNotificationsBottomSheetComponent
import com.tangem.features.pushnotifications.api.PushNotificationsParams
import com.tangem.features.send.api.NetworkSelectionComponent
import com.tangem.features.survey.NativeSurveyInviteComponent
import com.tangem.features.polymarket.api.walletblock.PolymarketWalletBlockComponent
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.wallet.WalletFeatureToggles
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent
import com.tangem.features.tangempay.component.TangemPayMainBlockComponent
import com.tangem.features.tangempay.components.TangemPayTransactionBottomSheetComponent
import com.tangem.features.tokenreceive.TokenReceiveComponent
import com.tangem.features.moneyaccount.main.component.MoneyAccountActivationComponent
import com.tangem.features.moneyaccount.main.component.MoneyAccountMainBlockComponent
import com.tangem.features.yield.supply.api.YieldSupplyDepositedWarningComponent
import com.tangem.features.yield.supply.api.promobottomsheet.YieldModePromoBottomSheetComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.launch

@OptIn(ExperimentalDecomposeApi::class)
@Suppress("LongParameterList", "LargeClass")
internal class WalletComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted navigate: (WalletRoute) -> Unit,
    feedV2ComponentFactory: FeedV2Component.Factory,
    tangemPayMainBlockComponentFactory: TangemPayMainBlockComponent.Factory,
    tangemPayAccountsBlockComponentFactory: TangemPayAccountsBlockComponent.Factory,
    moneyAccountMainBlockComponentFactory: MoneyAccountMainBlockComponent.Factory,
    polymarketWalletBlockComponentFactory: PolymarketWalletBlockComponent.Factory,
    referralMainButtonComponentFactory: ReferralMainButtonComponent.Factory,
    private val tangemPayTransactionBottomSheetComponentFactory: TangemPayTransactionBottomSheetComponent.Factory,
    private val paySupportAddressComponentFactory: PaySupportAddressComponent.Factory,
    private val renameWalletComponentFactory: RenameWalletComponent.Factory,
    private val askBiometryComponentFactory: AskBiometryComponent.Factory,
    private val pushNotificationsBottomSheetComponent: PushNotificationsBottomSheetComponent.Factory,
    private val tokenReceiveComponentFactory: TokenReceiveComponent.Factory,
    private val yieldSupplyDepositedWarningComponent: YieldSupplyDepositedWarningComponent.Factory,
    private val promoBannersBlockComponentFactory: PromoBannersBlockComponent.Factory,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    private val walletFeatureToggles: WalletFeatureToggles,
    private val networkSelectionComponentFactory: NetworkSelectionComponent.Factory,
    private val tokenActionsComponentFactory: TokenActionsComponent.Factory,
    private val portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
    private val manageFundsComponentFactory: ManageFundsComponent.Factory,
    private val yieldModePromoBottomSheetComponentFactory: YieldModePromoBottomSheetComponent.Factory,
    private val moneyAccountActivationComponentFactory: MoneyAccountActivationComponent.Factory,
    private val nativeSurveyInviteComponentFactory: NativeSurveyInviteComponent.Factory,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val model: WalletModel = getOrCreateModel()

    private val feedV2Component by lazy {
        feedV2ComponentFactory.create(
            context = child("feedV2Component"),
            params = FeedV2Component.Params(callback = model),
        )
    }
    private val tangemPayMainBlockComponent by lazy {
        tangemPayMainBlockComponentFactory.create(
            context = child("tangemPayMainBlockComponent"),
            params = Unit,
        )
    }
    private val tangemPayAccountsBlockComponent by lazy {
        tangemPayAccountsBlockComponentFactory.create(
            context = child("tangemPayAccountsBlockComponent"),
            params = TangemPayAccountsBlockComponent.Params(callback = model.tangemPayAccountsBlockCallback),
        )
    }
    private val moneyAccountMainBlockComponent by lazy {
        moneyAccountMainBlockComponentFactory.create(
            context = child("moneyAccountMainBlockComponent"),
            params = Unit,
        )
    }
    private val polymarketWalletBlockComponent by lazy {
        polymarketWalletBlockComponentFactory.create(
            context = child("polymarketWalletBlockComponent"),
            params = Unit,
        )
    }

    private val referralMainButtonComponent by lazy {
        referralMainButtonComponentFactory.create(
            context = child("referralMainButtonComponent"),
            params = Unit,
        )
    }

    private val promoBannersBlockComponent: PromoBannersBlockComponent by lazy {
        promoBannersBlockComponentFactory.create(
            context = child("promoBannersBlockComponent"),
            params = PromoBannersBlockComponent.Params(
                placeholder = PromoBannersBlockComponent.Placeholder.MAIN,
            ),
        )
    }

    init {
        lifecycle.subscribe(model.screenLifecycleProvider)
        doOnResume { model.onResume() }
        doOnResume(isOneTime = true) { model.suggestPromoSheet() }
        componentScope.launch { model.innerWalletRouter.navigateToFlow.collect { navigate(it) } }
    }

    private val dialog = childSlot(
        source = model.innerWalletRouter.dialogNavigation,
        serializer = WalletDialogConfig.serializer(),
        handleBackButton = true,
        childFactory = { dialogConfig, componentContext ->
            when (dialogConfig) {
                is WalletDialogConfig.RenameWallet -> {
                    renameWalletComponentFactory.create(
                        context = childByContext(componentContext),
                        params = RenameWalletComponent.Params(
                            userWalletId = dialogConfig.userWalletId,
                            currentName = dialogConfig.currentName,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.AskForBiometry -> {
                    askBiometryComponentFactory.create(
                        context = childByContext(componentContext),
                        params = AskBiometryComponent.Params(
                            isBottomSheetVariant = true,
                            modelCallbacks = model.askBiometryModelCallbacks,
                        ),
                    )
                }
                WalletDialogConfig.AskForPushNotifications -> pushNotificationsBottomSheetComponent.create(
                    context = childByContext(componentContext),
                    params = PushNotificationsParams(
                        isBottomSheet = true,
                        modelCallbacks = model.askForPushNotificationsModelCallbacks,
                        source = PushNotificationsFeatureEntry.Source.Main,
                    ),
                )
                is WalletDialogConfig.TokenReceive -> {
                    tokenReceiveComponentFactory.create(
                        context = childByContext(componentContext),
                        params = TokenReceiveComponent.Params(
                            config = dialogConfig.tokenReceiveConfig,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.YieldSupplyWarning -> {
                    yieldSupplyDepositedWarningComponent.create(
                        context = childByContext(componentContext),
                        params = YieldSupplyDepositedWarningComponent.Params(
                            cryptoCurrency = dialogConfig.cryptoCurrency,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                            tokenAction = dialogConfig.tokenAction,
                            modelCallback = object : YieldSupplyDepositedWarningComponent.ModelCallback {
                                override fun onYieldSupplyWarningAcknowledged(tokenAction: TokenAction) {
                                    dialogConfig.onWarningAcknowledged(tokenAction)
                                }
                            },
                        ),
                    )
                }
                is WalletDialogConfig.KycRejected -> {
                    KycRejectedComponent(
                        appComponentContext = childByContext(componentContext),
                        params = KycRejectedComponent.Params(
                            walletId = dialogConfig.walletId,
                            customerId = dialogConfig.customerId,
                            callbacks = model.tangemPayKycRejectedCallbacks,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.YieldModePromo -> {
                    yieldModePromoBottomSheetComponentFactory.create(
                        context = childByContext(componentContext),
                        params = YieldModePromoBottomSheetComponent.Params(
                            offer = dialogConfig.offer,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.SurveyInvite -> {
                    nativeSurveyInviteComponentFactory.create(
                        context = childByContext(componentContext),
                        params = NativeSurveyInviteComponent.Params(
                            invite = dialogConfig.invite,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.TokenActionList -> {
                    tokenActionsComponentFactory.create(
                        context = childByContext(componentContext),
                        params = TokenActionsComponent.Params(
                            actions = dialogConfig.actionList,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                            tokenRowUM = dialogConfig.tokenRowUM,
                            tokenRowState = dialogConfig.tokenRowState,
                            offsetX = dialogConfig.offsetX,
                            offsetY = dialogConfig.offsetY,
                        ),
                    )
                }
                is WalletDialogConfig.MoneyAccountActivation -> {
                    moneyAccountActivationComponentFactory.create(
                        context = childByContext(componentContext),
                        params = MoneyAccountActivationComponent.Params(
                            userWalletId = dialogConfig.userWalletId,
                            callback = model.moneyAccountActivationCallback,
                        ),
                    )
                }
                is WalletDialogConfig.AddFunds -> {
                    manageFundsComponentFactory.create(
                        context = childByContext(componentContext),
                        params = ManageFundsComponent.Params(
                            launchMode = ManageFundsComponent.LaunchMode.ChooseToken(dialogConfig.userWalletId),
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.Transfer -> {
                    manageFundsComponentFactory.create(
                        context = childByContext(componentContext),
                        params = ManageFundsComponent.Params(
                            launchMode = ManageFundsComponent.LaunchMode.ChooseToken(dialogConfig.userWalletId),
                            flowType = ManageFundsComponent.FlowType.Transfer,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.AddAndManage -> {
                    AddAndManageBottomSheetComponent(
                        appComponentContext = childByContext(componentContext),
                        params = AddAndManageBottomSheetComponent.Params(
                            userWalletId = dialogConfig.userWalletId,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                            onOrganizeTokensClick = {
                                model.innerWalletRouter.openOrganizeTokensScreen(dialogConfig.userWalletId)
                            },
                            onManageTokensClick = { accountId ->
                                model.innerWalletRouter.openManageTokensScreen(
                                    accountId = accountId,
                                    source = ManageTokensFeatureEntry.ManageTokens.Source.WALLET,
                                )
                            },
                        ),
                        portfolioSelectorComponentFactory = portfolioSelectorComponentFactory,
                    )
                }
                is WalletDialogConfig.OrganizeTokens -> {
                    OrganizeTokensComponent(
                        appComponentContext = childByContext(componentContext),
                        params = OrganizeTokensComponent.Params(
                            userWalletId = dialogConfig.userWalletId,
                            callback = model.innerWalletRouter.organizeCallbacks,
                        ),
                    )
                }
                is WalletDialogConfig.NetworkSelection -> {
                    networkSelectionComponentFactory.create(
                        context = childByContext(componentContext),
                        params = NetworkSelectionComponent.Params(
                            address = dialogConfig.address,
                            amount = dialogConfig.amount,
                            memo = dialogConfig.memo,
                            walletGroups = dialogConfig.walletGroups.map { walletGroup ->
                                NetworkSelectionComponent.Params.WalletGroup(
                                    userWalletId = walletGroup.userWalletId,
                                    walletName = walletGroup.walletName,
                                    accounts = walletGroup.accounts.map { accountGroup ->
                                        NetworkSelectionComponent.Params.AccountGroup(
                                            accountId = accountGroup.accountId,
                                            accountName = accountGroup.accountName,
                                            currencies = accountGroup.currencies,
                                            hiddenTokensCount = accountGroup.hiddenTokensCount,
                                        )
                                    },
                                )
                            },
                            onTokenSelected = { userWalletId, currency ->
                                model.innerWalletRouter.dialogNavigation.dismiss()
                                model.innerWalletRouter.openSend(
                                    userWalletId = userWalletId,
                                    currency = currency,
                                    address = dialogConfig.address,
                                    amount = dialogConfig.amount?.parseBigDecimal(currency.decimals),
                                    tag = dialogConfig.memo,
                                    entryType = SendFeatureEntry.Send.EntryType.Manual,
                                )
                            },
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.TangemPayTransactionDetails -> {
                    tangemPayTransactionBottomSheetComponentFactory.create(
                        context = childByContext(componentContext),
                        params = TangemPayTransactionBottomSheetComponent.Params(
                            isBalanceHidden = dialogConfig.isBalanceHidden,
                            transaction = dialogConfig.transaction,
                            userWalletId = dialogConfig.walletId,
                            customerId = dialogConfig.customerId,
                            onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                        ),
                    )
                }
                is WalletDialogConfig.PaySupportAddress -> paySupportAddressComponentFactory.create(
                    context = childByContext(componentContext),
                    params = PaySupportAddressComponent.Params(
                        address = dialogConfig.address,
                        sourceId = dialogConfig.sourceId,
                        logsPath = dialogConfig.logsPath,
                    ),
                    onDismiss = model.innerWalletRouter.dialogNavigation::dismiss,
                )
            }
        },
    )

    init {
        dialog.subscribe(lifecycle) { slot -> model.onDialogSlotChange(isShown = slot.child != null) }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val bottomSheetState = remember { mutableStateOf(BottomSheetState.COLLAPSED) }
        val dialogSlot by dialog.subscribeAsState()
        val uiState by model.uiState.collectAsStateWithLifecycle()
        val isShtorkaBlurEnabled by feedV2Component.isSheetBlurEnabled.collectAsStateWithLifecycle()
        val isShtorkaPartialExpansionSupported by feedV2Component.isPartialExpansionSupported.subscribeAsState()
        val isReferralButtonVisible by referralMainButtonComponent.isVisible.collectAsStateWithLifecycle()
        WalletScreen(
            state = uiState,
            promoBannersBlockComponent = promoBannersBlockComponent,
            tangemPayComponent = tangemPayMainBlockComponent,
            moneyAccountComponent = moneyAccountMainBlockComponent,
            tangemPayAccountsBlockComponent = tangemPayAccountsBlockComponent.takeIf {
                tangemPayFeatureToggles.isReduceMainDependenciesEnabled
            },
            polymarketComponent = polymarketWalletBlockComponent,
            modifier = modifier.trackUserInteraction(model.userInteractionTracker),
            topBarAccessory = if (isReferralButtonVisible) {
                { onExpandedChange ->
                    referralMainButtonComponent.Content(onExpandedChange = onExpandedChange, modifier = Modifier)
                }
            } else {
                null
            },
            isShtorkaBlurEnabled = { isShtorkaBlurEnabled },
            isShtorkaPartialExpansionSupported = isShtorkaPartialExpansionSupported,
            shtorkaAutoOpen = model.shtorkaAutoOpen.takeIf { walletFeatureToggles.isShtorkaAutoOpenEnabled },
            shtorkaHeaderContent = { sheetExpansion, onExpandSheet ->
                feedV2Component.Header(
                    sheetExpansion = sheetExpansion,
                    onExpandSheet = onExpandSheet,
                    modifier = Modifier,
                )
            },
            shtorkaContent = { onExpandSheet ->
                feedV2Component.Content(
                    bottomSheetState = bottomSheetState,
                    // The shtorka pins the grabber + search bar over the content
                    contentPadding = PaddingValues(top = ShtorkaSheetHeaderHeight),
                    onExpandSheet = onExpandSheet,
                    modifier = Modifier,
                )
            },
            onBottomSheetStateChange = { bottomSheetState.value = it },
        )

        when (val dialogComponent = dialogSlot.child?.instance) {
            is ComposableDialogComponent -> dialogComponent.Dialog()
            is DefaultTokenActionsComponent -> {
                dialogComponent.Content(Modifier.hazeEffectTangem())
            }
            is ComposableBottomSheetComponent -> dialogComponent.BottomSheet()
            else -> {}
        }
        if (tangemPayFeatureToggles.isReduceMainDependenciesEnabled) {
            tangemPayAccountsBlockComponent.BottomSheets()
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(appComponentContext: AppComponentContext, navigate: (WalletRoute) -> Unit): WalletComponent
    }
}