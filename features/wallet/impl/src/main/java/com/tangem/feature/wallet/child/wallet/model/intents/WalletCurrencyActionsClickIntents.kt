package com.tangem.feature.wallet.child.wallet.model.intents

import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.blockchain.common.address.AddressType
import com.tangem.common.ui.bottomsheet.chooseaddress.ChooseAddressBottomSheetConfig
import com.tangem.common.ui.bottomsheet.receive.AddressModel
import com.tangem.common.ui.bottomsheet.receive.mapToAddressModels
import com.tangem.common.ui.tokens.getUnavailabilityReasonText
import com.tangem.common.ui.tokens.getUnavailabilityReasonTitle
import com.tangem.common.ui.backup.BackupErrorWarningSender
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic.ButtonSupport
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.haptic.VibratorHapticManager
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.usecase.IsCryptoCurrencyCouldHideUseCase
import com.tangem.domain.account.status.usecase.ManageCryptoCurrenciesUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.extenstions.unwrap
import com.tangem.domain.core.lce.Lce
import com.tangem.domain.core.utils.lceError
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.exchange.RampStateManager
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.onramp.model.OnrampSource
import com.tangem.domain.staking.model.StakingOption
import com.tangem.domain.stories.GetStoryContentUseCase
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.domain.tokens.NeedShowYieldSupplyDepositedWarningUseCase
import com.tangem.domain.tokens.SaveViewedTokenReceiveWarningUseCase
import com.tangem.domain.tokens.SaveViewedYieldSupplyWarningUseCase
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.tokens.model.analytics.TokenReceiveCopyActionSource
import com.tangem.domain.tokens.model.analytics.TokenReceiveNewAnalyticsEvent
import com.tangem.domain.tokens.model.analytics.TokenScreenAnalyticsEvent
import com.tangem.domain.tokens.model.analytics.TokenScreenAnalyticsEvent.Companion.AVAILABLE
import com.tangem.domain.tokens.model.analytics.TokenScreenAnalyticsEvent.Companion.toReasonAnalyticsText
import com.tangem.domain.tokens.model.details.TokenAction
import com.tangem.domain.transaction.usecase.ReceiveAddressesFactory
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.wallets.usecase.GetExploreUrlUseCase
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.feature.wallet.impl.R
import com.tangem.feature.wallet.presentation.wallet.analytics.WalletScreenAnalyticsEvent
import com.tangem.feature.wallet.presentation.wallet.analytics.WalletScreenAnalyticsEvent.MainScreen
import com.tangem.feature.wallet.presentation.wallet.domain.unwrap
import com.tangem.feature.wallet.presentation.wallet.state.WalletStateController
import com.tangem.feature.wallet.presentation.wallet.state.model.*
import com.tangem.feature.wallet.presentation.wallet.state.transformers.CloseBottomSheetTransformer
import com.tangem.feature.wallet.presentation.wallet.state.utils.WalletEventSender
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorAction
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorSource
import com.tangem.features.onramp.OfframpLauncher
import com.tangem.features.onramp.OnrampFeatureEntry
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.staking.api.StakingFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

interface WalletCurrencyActionsClickIntents {

    fun onSendClick(
        accountId: AccountId,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        unavailabilityReason: ScenarioUnavailabilityReason,
    )

    fun onSellClick(cryptoCurrencyStatus: CryptoCurrencyStatus, unavailabilityReason: ScenarioUnavailabilityReason)

    fun onBuyClick(
        accountId: AccountId,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        unavailabilityReason: ScenarioUnavailabilityReason,
    )

    fun onSwapClick(
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        accountId: AccountId,
        unavailabilityReason: ScenarioUnavailabilityReason,
    )

    fun onReceiveClick(accountId: AccountId, cryptoCurrencyStatus: CryptoCurrencyStatus, event: AnalyticsEvent? = null)

    fun onStakeClick(accountId: AccountId, cryptoCurrencyStatus: CryptoCurrencyStatus, option: StakingOption?)

    fun onUnavailableTokenActionClick(unavailabilityReason: ScenarioUnavailabilityReason)

    fun onCopyAddressLongClick(cryptoCurrencyStatus: CryptoCurrencyStatus): TextReference?

    fun onCopyAddressClick(accountId: AccountId, cryptoCurrencyStatus: CryptoCurrencyStatus)

    fun onHideTokensClick(accountId: AccountId, cryptoCurrencyStatus: CryptoCurrencyStatus)

    fun onPerformHideToken(accountId: AccountId, cryptoCurrencyStatus: CryptoCurrencyStatus)

    fun onExploreClick()

    fun onAnalyticsClick(cryptoCurrencyStatus: CryptoCurrencyStatus)

    fun onMultiWalletBuyClick(userWalletId: UserWalletId, screenType: String)

    fun onMultiWalletSellClick(userWalletId: UserWalletId)

    fun onMultiWalletSwapClick(userWalletId: UserWalletId)
}

@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class WalletCurrencyActionsClickIntentsImplementor @Inject constructor(
    private val stateHolder: WalletStateController,
    private val walletEventSender: WalletEventSender,
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase,
    private val walletManagersFacade: WalletManagersFacade,
    private val isDemoCardUseCase: IsDemoCardUseCase,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val getExploreUrlUseCase: GetExploreUrlUseCase,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getStoryContentUseCase: GetStoryContentUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val jointAccountAnalyticsEvents: ExternalJointAccountAnalyticsEvents,
    private val dispatchers: CoroutineDispatcherProvider,
    private val offrampLauncher: OfframpLauncher,
    private val vibratorHapticManager: VibratorHapticManager,
    private val clipboardManager: ClipboardManager,
    private val navigationRouter: Router,
    private val rampStateManager: RampStateManager,
    private val saveViewedTokenReceiveWarningUseCase: SaveViewedTokenReceiveWarningUseCase,
    private val receiveAddressesFactory: ReceiveAddressesFactory,
    private val needShowYieldSupplyDepositedWarningUseCase: NeedShowYieldSupplyDepositedWarningUseCase,
    private val saveViewedYieldSupplyWarningUseCase: SaveViewedYieldSupplyWarningUseCase,
    private val isCryptoCurrencyCouldHideUseCase: IsCryptoCurrencyCouldHideUseCase,
    private val manageCryptoCurrenciesUseCase: ManageCryptoCurrenciesUseCase,
    private val uiMessageSender: UiMessageSender,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val backupErrorWarningSender: BackupErrorWarningSender,
) : BaseWalletClickIntents(), WalletCurrencyActionsClickIntents {

    override fun onSendClick(
        accountId: AccountId,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        unavailabilityReason: ScenarioUnavailabilityReason,
    ) {
        analyticsEventHandler.send(
            event = TokenScreenAnalyticsEvent.ButtonWithParams.ButtonSend(
                token = cryptoCurrencyStatus.currency.symbol,
                status = unavailabilityReason.toReasonAnalyticsText(),
                blockchain = cryptoCurrencyStatus.currency.network.name,
            ),
        )

        if (handleUnavailabilityReason(unavailabilityReason)) return

        modelScope.launch(dispatchers.main) {
            if (needShowYieldSupplyWarning(cryptoCurrencyStatus)) {
                stateHolder.hideBottomSheet()
                router.openYieldSupplyBottomSheet(
                    cryptoCurrency = cryptoCurrencyStatus.currency,
                    tokenAction = TokenAction.Send,
                    onWarningAcknowledged = { tokenAction ->
                        modelScope.launch {
                            saveViewedYieldSupplyWarningUseCase(cryptoCurrencyStatus.currency.name)
                            stateHolder.hideBottomSheet()
                            navigateToSend(cryptoCurrencyStatus, accountId.userWalletId)
                        }
                    },
                )
            } else {
                navigateToSend(cryptoCurrencyStatus, accountId.userWalletId)
            }
        }
    }

    override fun onReceiveClick(
        accountId: AccountId,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        event: AnalyticsEvent?,
    ) {
        analyticsEventHandler.send(
            event = TokenScreenAnalyticsEvent.ButtonWithParams.ButtonReceive(
                token = cryptoCurrencyStatus.currency.symbol,
                status = AVAILABLE,
                blockchain = cryptoCurrencyStatus.currency.network.name,
            ),
        )

        event?.let { analyticsEventHandler.send(it) }

        warnAboutBackupErrorOrProceed(accountId.userWalletId) {
            openReceive(cryptoCurrencyStatus)
        }
    }

    private fun openReceive(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        modelScope.launch(dispatchers.main) {
            if (needShowYieldSupplyWarning(cryptoCurrencyStatus)) {
                stateHolder.hideBottomSheet()
                router.openYieldSupplyBottomSheet(
                    cryptoCurrency = cryptoCurrencyStatus.currency,
                    tokenAction = TokenAction.Receive,
                    onWarningAcknowledged = { tokenAction ->
                        modelScope.launch {
                            saveViewedTokenReceiveWarningUseCase(cryptoCurrencyStatus.currency.name)
                            saveViewedYieldSupplyWarningUseCase(cryptoCurrencyStatus.currency.name)
                            stateHolder.hideBottomSheet()
                            navigateToReceive(cryptoCurrencyStatus)
                        }
                    },
                )
            } else {
                navigateToReceive(cryptoCurrencyStatus)
            }
        }
    }

    override fun onCopyAddressLongClick(cryptoCurrencyStatus: CryptoCurrencyStatus): TextReference? {
        val networkAddress = cryptoCurrencyStatus.value.networkAddress ?: return null
        val cryptoCurrency = cryptoCurrencyStatus.currency
        val addresses = networkAddress.availableAddresses.mapToAddressModels(cryptoCurrency).toImmutableList()
        val defaultAddress = addresses.firstOrNull()?.value ?: return null

        vibratorHapticManager.performOneTime(TangemHapticEffect.OneTime.Click)
        clipboardManager.setText(text = defaultAddress, isSensitive = true)
        analyticsEventHandler.send(
            TokenReceiveNewAnalyticsEvent.ButtonCopyAddress(
                token = cryptoCurrency.symbol,
                blockchainName = cryptoCurrency.network.name,
                tokenReceiveSource = TokenReceiveCopyActionSource.Main,
            ),
        )
        return resourceReference(R.string.wallet_notification_address_copied)
    }

    override fun onCopyAddressClick(accountId: AccountId, cryptoCurrencyStatus: CryptoCurrencyStatus) {
        analyticsEventHandler.send(
            event = TokenReceiveNewAnalyticsEvent.ButtonCopyAddress(
                token = cryptoCurrencyStatus.currency.symbol,
                blockchainName = cryptoCurrencyStatus.currency.network.name,
                tokenReceiveSource = TokenReceiveCopyActionSource.Main,
            ),
        )

        modelScope.launch(dispatchers.main) {
            walletManagersFacade.getDefaultAddress(
                userWalletId = accountId.userWalletId,
                network = cryptoCurrencyStatus.currency.network,
            )?.let { address ->
                stateHolder.update(CloseBottomSheetTransformer(userWalletId = accountId.userWalletId))

                clipboardManager.setText(text = address, isSensitive = true)
                walletEventSender.send(event = WalletEvent.CopyAddress)
            }
        }
    }

    override fun onHideTokensClick(accountId: AccountId, cryptoCurrencyStatus: CryptoCurrencyStatus) {
        analyticsEventHandler.send(
            event = TokenScreenAnalyticsEvent.ButtonRemoveToken(cryptoCurrencyStatus.currency.symbol),
        )

        modelScope.launch(dispatchers.main) {
            val currency = cryptoCurrencyStatus.currency
            val canHide = isCryptoCurrencyCouldHideUseCase(
                userWalletId = accountId.userWalletId,
                cryptoCurrency = currency,
            )

            if (canHide) {
                uiMessageSender.send(
                    WalletAlertUM.hideTokenConfirm(cryptoCurrency = cryptoCurrencyStatus.currency) {
                        onPerformHideToken(accountId, cryptoCurrencyStatus)
                    },
                )
            } else {
                uiMessageSender.send(WalletAlertUM.unableHideToken(cryptoCurrency = cryptoCurrencyStatus.currency))
            }
        }
    }

    override fun onPerformHideToken(accountId: AccountId, cryptoCurrencyStatus: CryptoCurrencyStatus) {
        modelScope.launch(dispatchers.io) {
            manageCryptoCurrenciesUseCase(accountId = accountId, remove = cryptoCurrencyStatus.currency)
                .fold(
                    ifLeft = {
                        walletEventSender.send(
                            event = WalletEvent.ShowError(text = resourceReference(R.string.common_error)),
                        )
                    },
                    ifRight = {
                        router.dialogNavigation.dismiss()
                    },
                )
        }
    }

    override fun onSellClick(
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        unavailabilityReason: ScenarioUnavailabilityReason,
    ) {
        analyticsEventHandler.send(
            event = TokenScreenAnalyticsEvent.ButtonWithParams.ButtonSell(
                token = cryptoCurrencyStatus.currency.symbol,
                status = unavailabilityReason.toReasonAnalyticsText(),
                blockchain = cryptoCurrencyStatus.currency.network.name,
            ),
        )

        if (handleUnavailabilityReason(unavailabilityReason)) return

        showErrorIfDemoModeOrElse { userWallet ->
            modelScope.launch(dispatchers.main) {
                offrampLauncher.launch(
                    userWalletId = userWallet.walletId,
                    cryptoCurrencyStatus = cryptoCurrencyStatus,
                    appCurrencyCode = getSelectedAppCurrencyUseCase.unwrap().code,
                )
            }
        }
    }

    override fun onBuyClick(
        accountId: AccountId,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        unavailabilityReason: ScenarioUnavailabilityReason,
    ) {
        analyticsEventHandler.send(
            event = TokenScreenAnalyticsEvent.ButtonWithParams.ButtonBuy(
                token = cryptoCurrencyStatus.currency.symbol,
                status = unavailabilityReason.toReasonAnalyticsText(),
                blockchain = cryptoCurrencyStatus.currency.network.name,
            ),
        )

        if (handleUnavailabilityReason(unavailabilityReason)) return

        warnAboutBackupErrorOrProceed(accountId.userWalletId) {
            navigationRouter.push(
                OnrampFeatureEntry.Onramp(
                    userWalletId = accountId.userWalletId,
                    currency = cryptoCurrencyStatus.currency,
                    source = OnrampSource.TOKEN_LONG_TAP,
                ),
            )
        }
    }

    override fun onSwapClick(
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        accountId: AccountId,
        unavailabilityReason: ScenarioUnavailabilityReason,
    ) {
        analyticsEventHandler.send(
            event = TokenScreenAnalyticsEvent.ButtonWithParams.ButtonExchange(
                token = cryptoCurrencyStatus.currency.symbol,
                status = unavailabilityReason.toReasonAnalyticsText(),
                blockchain = cryptoCurrencyStatus.currency.network.name,
            ),
        )

        if (unavailabilityReason == ScenarioUnavailabilityReason.JointAccount) {
            analyticsEventHandler.send(
                event = jointAccountAnalyticsEvents.fakedoorPopupDisplayed(
                    source = FakedoorSource.MainScreenSwap,
                    action = FakedoorAction.Swap,
                    currency = cryptoCurrencyStatus.currency,
                ),
            )
        }

        if (handleUnavailabilityReason(unavailabilityReason)) return

        modelScope.launch(dispatchers.main) {
            if (needShowYieldSupplyWarning(cryptoCurrencyStatus)) {
                stateHolder.hideBottomSheet()
                router.openYieldSupplyBottomSheet(
                    cryptoCurrency = cryptoCurrencyStatus.currency,
                    tokenAction = TokenAction.Swap,
                    onWarningAcknowledged = { tokenAction ->
                        modelScope.launch {
                            saveViewedYieldSupplyWarningUseCase(cryptoCurrencyStatus.currency.name)
                            stateHolder.hideBottomSheet()
                            navigateToSwap(cryptoCurrencyStatus, accountId.userWalletId)
                        }
                    },
                )
            } else {
                navigateToSwap(cryptoCurrencyStatus, accountId.userWalletId)
            }
        }
    }

    override fun onExploreClick() {
        showErrorIfDemoModeOrElse(action = ::openExplorer)
    }

    override fun onAnalyticsClick(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        modelScope.launch {
            val rawId = cryptoCurrencyStatus.currency.id.rawCurrencyId ?: return@launch

            val tokenMarketParams = TokenMarketParams(
                id = rawId,
                name = cryptoCurrencyStatus.currency.name,
                symbol = cryptoCurrencyStatus.currency.symbol,
                tokenQuotes = TokenMarketParams.Quotes(
                    currentPrice = cryptoCurrencyStatus.value.fiatRate ?: BigDecimal.ZERO,
                    h24Percent = cryptoCurrencyStatus.value.priceChange,
                    weekPercent = null,
                    monthPercent = null,
                ),
                imageUrl = cryptoCurrencyStatus.currency.iconUrl,
            )
            navigationRouter.push(
                FeedFeatureEntry.MarketsTokenDetails(
                    token = tokenMarketParams,
                    appCurrency = getSelectedAppCurrencyUseCase.unwrap(),
                    shouldShowPortfolio = false,
                    analyticsParams = FeedFeatureEntry.MarketsTokenDetails.AnalyticsParams(
                        blockchain = cryptoCurrencyStatus.currency.network.name,
                        source = "Main",
                    ),
                ),
            )

            stateHolder.update(CloseBottomSheetTransformer(userWalletId = stateHolder.getSelectedWalletId()))
        }
    }

    override fun onStakeClick(
        accountId: AccountId,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        option: StakingOption?,
    ) {
        stateHolder.update(CloseBottomSheetTransformer(userWalletId = accountId.userWalletId))

        val integrationId = option?.integrationId ?: return

        modelScope.launch {
            val cryptoCurrency = cryptoCurrencyStatus.currency

            navigationRouter.push(
                StakingFeatureEntry(
                    userWalletId = accountId.userWalletId,
                    cryptoCurrency = cryptoCurrency,
                    integrationId = integrationId,
                ),
            )
        }
    }

    override fun onMultiWalletSellClick(userWalletId: UserWalletId) {
        onMultiWalletActionClick(
            statusFlow = rampStateManager.getSellInitializationStatus(),
            route = OnrampFeatureEntry.Sell(userWalletId = userWalletId),
            eventCreator = WalletScreenAnalyticsEvent.MainScreen::ButtonSell,
        )
    }

    override fun onMultiWalletSwapClick(userWalletId: UserWalletId) {
        if (!isMultiWalletTokensLoaded()) return

        modelScope.launch {
            val swapRoute = getSwapRoute(
                SwapFeatureEntry(
                    userWalletId = userWalletId,
                    screenSource = AnalyticsParam.ScreensSources.Main.value,
                ),
            )
            onMultiWalletActionClick(
                statusFlow = rampStateManager.getExpressInitializationStatus(userWalletId),
                route = swapRoute,
                eventCreator = WalletScreenAnalyticsEvent.MainScreen::ButtonSwap,
            )
        }
    }

    override fun onMultiWalletBuyClick(userWalletId: UserWalletId, screenType: String) {
        warnAboutBackupErrorOrProceed(userWalletId) {
            onMultiWalletActionClick(
                statusFlow = rampStateManager.getExpressInitializationStatus(userWalletId),
                route = OnrampFeatureEntry.Buy(userWalletId = userWalletId),
                eventCreator = { status ->
                    WalletScreenAnalyticsEvent.MainScreen.ButtonBuy(status = status, screenType = screenType)
                },
            )
        }
    }

    private fun openExplorer(userWallet: UserWallet) {
        val userWalletId = userWallet.walletId

        modelScope.launch(dispatchers.main) {
            val currencyStatus = singleAccountStatusListSupplier.unwrap(userWalletId) ?: return@launch

            when (val addresses = currencyStatus.value.networkAddress) {
                is NetworkAddress.Selectable -> {
                    showChooseAddressBottomSheet(userWalletId, addresses, currencyStatus.currency)
                }
                is NetworkAddress.Single -> {
                    router.openUrl(
                        url = getExploreUrlUseCase(
                            userWalletId = userWalletId,
                            currency = currencyStatus.currency,
                            addressType = AddressType.Default,
                        ),
                    )
                }
                null -> Unit
            }
        }
    }

    private fun showChooseAddressBottomSheet(
        userWalletId: UserWalletId,
        addresses: NetworkAddress,
        currency: CryptoCurrency,
    ) {
        stateHolder.showBottomSheet(
            ChooseAddressBottomSheetConfig(
                currency = currency,
                networkAddress = addresses,
                onClick = { addressModel ->
                    onAddressTypeSelected(
                        userWalletId = userWalletId,
                        currency = currency,
                        addressModel = addressModel,
                    )
                },
            ),
            userWalletId,
        )
    }

    private fun onAddressTypeSelected(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        addressModel: AddressModel,
    ) {
        modelScope.launch(dispatchers.main) {
            router.openUrl(
                url = getExploreUrlUseCase(
                    userWalletId = userWalletId,
                    currency = currency,
                    addressType = AddressType.valueOf(addressModel.type.name),
                ),
            )

            stateHolder.update(
                CloseBottomSheetTransformer(userWalletId = userWalletId),
            )
        }
    }

    private fun showErrorIfDemoModeOrElse(action: (UserWallet) -> Unit) {
        val selectedWallet = getSelectedWalletSyncUseCase.unwrap() ?: return

        if (selectedWallet is UserWallet.Cold && isDemoCardUseCase(cardId = selectedWallet.cardId)) {
            stateHolder.update(CloseBottomSheetTransformer(userWalletId = stateHolder.getSelectedWalletId()))

            walletEventSender.send(
                event = WalletEvent.ShowError(
                    text = resourceReference(id = R.string.alert_demo_feature_disabled),
                ),
            )
        } else {
            action(selectedWallet)
        }
    }

    override fun onUnavailableTokenActionClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        handleUnavailabilityReason(unavailabilityReason = unavailabilityReason)
    }

    private fun handleUnavailabilityReason(unavailabilityReason: ScenarioUnavailabilityReason): Boolean {
        if (unavailabilityReason == ScenarioUnavailabilityReason.None) return false

        uiMessageSender.send(
            DialogMessage(
                message = unavailabilityReason.getUnavailabilityReasonText(),
                title = unavailabilityReason.getUnavailabilityReasonTitle(),
            ),
        )

        return true
    }

    private fun warnAboutBackupErrorOrProceed(userWalletId: UserWalletId, onProceed: () -> Unit) {
        val userWallet = getUserWalletUseCase(userWalletId).getOrNull()
        if (userWallet == null) {
            onProceed()
            return
        }

        backupErrorWarningSender.forWallet(
            scope = modelScope,
            userWallet = userWallet,
            onWarningShown = stateHolder::hideBottomSheet,
            onSupportClick = { analyticsEventHandler.send(ButtonSupport(source = AnalyticsParam.ScreensSources.Main)) },
            onProceed = onProceed,
        )
    }

    private fun isMultiWalletTokensLoaded(): Boolean {
        val selectedWalletUM = stateHolder.getSelectedWalletUM() as? WalletUM.Content ?: return false
        return selectedWalletUM.tokensListUM is WalletTokensListUM.Content
    }

    private fun onMultiWalletActionClick(
        statusFlow: Flow<Lce<Throwable, Any>>,
        route: FeatureEntry,
        eventCreator: (MainScreen.Status) -> WalletScreenAnalyticsEvent.MainScreen,
    ) {
        modelScope.launch {
            statusFlow.foldStatus(
                onContent = { handleContent(route, eventCreator) },
                onError = {
                    analyticsEventHandler.send(event = eventCreator(MainScreen.Status.Error))
                    uiMessageSender.send(WalletAlertUM.unavailableOperation())
                },
                onLoading = { handleLoading(eventCreator) },
            )
        }
    }

    private suspend fun Flow<Lce<Throwable, Any>>.foldStatus(
        onContent: () -> Unit,
        onError: () -> Unit,
        onLoading: () -> Unit,
    ) {
        val status = firstOrNull() ?: IllegalStateException("Status is null").lceError()

        when (status) {
            is Lce.Content -> onContent()
            is Lce.Error -> onError()
            is Lce.Loading -> onLoading()
        }
    }

    private fun handleContent(
        route: FeatureEntry,
        eventCreator: (MainScreen.Status) -> WalletScreenAnalyticsEvent.MainScreen,
    ) {
        analyticsEventHandler.send(event = eventCreator(MainScreen.Status.Success))

        navigationRouter.push(route = route)
    }

    private fun handleLoading(eventCreator: (MainScreen.Status) -> WalletScreenAnalyticsEvent.MainScreen) {
        analyticsEventHandler.send(event = eventCreator(MainScreen.Status.Pending))

        uiMessageSender.send(WalletAlertUM.providersStillLoading())
    }

    private suspend fun getSwapRoute(targetRoute: FeatureEntry): FeatureEntry {
        val maybeSwapStories = getStoryContentUseCase.invokeSync(StoryContentIds.STORY_FIRST_TIME_SWAP.id)
        val shouldShowSwapStories = maybeSwapStories.getOrNull() != null

        return if (shouldShowSwapStories) {
            StoriesFeatureEntry(
                storyId = StoryContentIds.STORY_FIRST_TIME_SWAP.id,
                nextScreen = targetRoute,
                screenSource = AnalyticsParam.ScreensSources.Main.value,
            )
        } else {
            targetRoute
        }
    }

    private suspend fun configureReceiveAddresses(cryptoCurrencyStatus: CryptoCurrencyStatus): TokenReceiveConfig? {
        val userWalletId = stateHolder.getSelectedWalletId()
        return receiveAddressesFactory.create(
            status = cryptoCurrencyStatus,
            userWalletId = userWalletId,
        )
    }

    private suspend fun needShowYieldSupplyWarning(cryptoCurrencyStatus: CryptoCurrencyStatus): Boolean {
        return needShowYieldSupplyDepositedWarningUseCase(cryptoCurrencyStatus)
    }

    private fun navigateToSend(cryptoCurrencyStatus: CryptoCurrencyStatus, userWalletId: UserWalletId) {
        stateHolder.update(CloseBottomSheetTransformer(userWalletId = userWalletId))
        val route = SendFeatureEntry.Send(
            currency = cryptoCurrencyStatus.currency,
            userWalletId = userWalletId,
        )

        navigationRouter.push(route)
    }

    private fun navigateToSwap(cryptoCurrencyStatus: CryptoCurrencyStatus, userWalletId: UserWalletId) {
        navigationRouter.push(
            SwapFeatureEntry(
                fromCryptoCurrency = cryptoCurrencyStatus.currency,
                userWalletId = userWalletId,
                screenSource = AnalyticsParam.ScreensSources.LongTap.value,
            ),
        )
    }

    private fun navigateToReceive(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        stateHolder.hideBottomSheet()
        modelScope.launch {
            configureReceiveAddresses(cryptoCurrencyStatus = cryptoCurrencyStatus)?.let {
                router.openTokenReceiveBottomSheet(it)
            }
        }
    }
}