package com.tangem.features.collectibles.impl.main.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusFetcher
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.collectibles.CollectiblesAccountError
import com.tangem.domain.collectibles.usecase.CreateOrReactivateCollectiblesAccountUseCase
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.account.CollectiblesVaultBalance
import com.tangem.domain.tokens.GetViewedTokenReceiveWarningUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ActivityType
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ErrorSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.PackUnopenedSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ReceiveMethod
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.SupportSource
import com.tangem.domain.collectibles.models.CollectiblesRegionStatus
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.features.collectibles.impl.common.ui.handleRegionStatus
import com.tangem.features.collectibles.impl.common.ui.regionRestrictionDescription
import com.tangem.features.collectibles.impl.main.CollectiblesMainBottomSheetConfig
import com.tangem.features.collectibles.impl.main.CollectiblesMainComponent
import com.tangem.features.collectibles.impl.addfunds.CollectiblesReceiveConfigFactory
import com.tangem.features.collectibles.impl.main.model.converter.CollectiblesActionsConverter
import com.tangem.features.collectibles.impl.main.model.converter.CollectiblesBalanceConverter
import com.tangem.features.collectibles.impl.main.model.converter.CollectiblesMenuItem
import com.tangem.features.collectibles.impl.main.model.converter.CollectiblesMenuConverter
import com.tangem.features.collectibles.impl.main.model.converter.CollectiblesRelinkConverter
import com.tangem.features.collectibles.impl.main.ui.state.CollectiblesMainUM
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoriesPreloader
import com.tangem.features.collectibles.impl.support.CollectiblesSupportChatRouteFactory
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.domain.collectibles.models.CollectiblePendingPack
import com.tangem.domain.collectibles.usecase.DismissCollectiblePendingPackUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblePendingPacksUseCase
import com.tangem.features.collectibles.impl.main.model.converter.CollectiblesPendingPacksConverter
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.collections.immutable.persistentListOf
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Model of the screen's own chrome — balance, actions, the collection widget and the menu. The packs catalogue
 * itself lives in the embedded discovery component.
 */
@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class CollectiblesMainModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val createOrReactivateCollectiblesAccountUseCase: CreateOrReactivateCollectiblesAccountUseCase,
    private val collectiblesAccountStatusSupplier: CollectiblesAccountStatusSupplier,
    private val collectiblesAccountRepository: CollectiblesAccountRepository,
    private val collectiblesAccountStatusFetcher: CollectiblesAccountStatusFetcher,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val getCollectiblePendingPacksUseCase: GetCollectiblePendingPacksUseCase,
    private val dismissCollectiblePendingPackUseCase: DismissCollectiblePendingPackUseCase,
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase,
    private val supportChatRouteFactory: CollectiblesSupportChatRouteFactory,
    private val storiesPreloader: CollectiblesStoriesPreloader,
    private val getViewedTokenReceiveWarningUseCase: GetViewedTokenReceiveWarningUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesMainComponent.Params>()

    private val balanceConverter = CollectiblesBalanceConverter()
    private val actionsConverter = CollectiblesActionsConverter(
        onAddFundsClick = ::onAddFundsClick,
        onWithdrawalClick = ::onWithdrawalClick,
    )
    private val menuConverter = CollectiblesMenuConverter(
        onMenuClick = ::onMenuClick,
        onDismiss = ::onMenuDismiss,
        onItemClick = ::onMenuItemClick,
    )
    private val relinkConverter = CollectiblesRelinkConverter(
        isHotWallet = userWalletsListRepository.getSyncOrNull(params.userWalletId)?.isHotWallet == true,
        onRelinkClick = ::onRelinkClick,
    )
    private val pendingPacksConverter = CollectiblesPendingPacksConverter(
        onOpenPackClick = { pack ->
            reopenPack(txId = pack.txId, machineId = pack.machineId, isTurboEnabled = pack.isTurboModeEnabled)
        },
        onGetAssistanceClick = ::onFailedPackAssistanceClick,
        onCloseClick = ::onPendingPackCloseClick,
    )

    val bottomSheetNavigation = SlotNavigation<CollectiblesMainBottomSheetConfig>()

    val uiState: StateFlow<CollectiblesMainUM>
        field = MutableStateFlow(buildInitialState())

    private var vaultStatus: CollectiblesVaultBalance? = null

    private var pendingPacks: List<CollectiblePendingPack> = emptyList()
    private val pendingPacksJobHolder = JobHolder()
    private val addFundsJobHolder = JobHolder()

    init {
        observeBalance()
        observeCollectiblesStatus()
        refreshRegion()
        storiesPreloader.preload()
    }

    fun onScreenShown() {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.AccountScreenOpened(params.entrySource))
    }

    fun onScreenResumed() {
        modelScope.launch {
            collectiblesAccountStatusFetcher(CollectiblesAccountStatusFetcher.Params(params.userWalletId))
                .onLeft { error -> TangemLogger.e("Unable to refresh the collectibles account", error) }
        }
        observePendingPacks()
    }

    fun onScreenPaused() {
        pendingPacksJobHolder.cancel()
    }

    fun onPackClick(externalId: String) {
        val readyToOpen = pendingPacks.firstNotNullOfOrNull { it as? CollectiblePendingPack.ReadyToOpen }

        when {
            readyToOpen != null -> {
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.PackUnopenedShown(PackUnopenedSource.AccountScreen),
                )
                bottomSheetNavigation.activate(
                    CollectiblesMainBottomSheetConfig.PackUnopened(
                        txId = readyToOpen.txId,
                        machineId = readyToOpen.machineId,
                        isTurboModeEnabled = readyToOpen.isTurboModeEnabled,
                    ),
                )
            }
            pendingPacks.any { it is CollectiblePendingPack.PaymentInProgress } -> {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.PaymentInProgressShown())
                bottomSheetNavigation.activate(CollectiblesMainBottomSheetConfig.PaymentInProgress)
            }
            else -> router.push(CollectiblesRoute.MachineDetails(externalId = externalId))
        }
    }

    fun onOpenUnopenedPack(config: CollectiblesMainBottomSheetConfig.PackUnopened) {
        bottomSheetNavigation.dismiss()
        reopenPack(txId = config.txId, machineId = config.machineId, isTurboEnabled = config.isTurboModeEnabled)
    }

    private fun observePendingPacks() {
        getCollectiblePendingPacksUseCase(params.userWalletId)
            .onEach { packs ->
                pendingPacks = packs
                uiState.update { state -> state.copy(pendingPacks = pendingPacksConverter.convert(packs)) }
            }
            .launchIn(modelScope)
            .saveIn(pendingPacksJobHolder)
    }

    private fun reopenPack(txId: String, machineId: String, isTurboEnabled: Boolean) {
        router.push(
            CollectiblesRoute.ConfirmOrder(machineId = machineId, isTurboEnabled = isTurboEnabled, reopenTxId = txId),
        )
    }

    private fun onPendingPackCloseClick(txId: String) {
        modelScope.launch { dismissCollectiblePendingPackUseCase(txId) }
    }

    private fun observeBalance() {
        combine(
            flow = collectiblesAccountStatusSupplier(params.userWalletId),
            flow2 = getSelectedAppCurrencyUseCase.invokeOrDefault(),
            flow3 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
        ) { status, appCurrency, isBalanceHidden ->
            vaultStatus = status.balance

            val balance = balanceConverter.convert(
                CollectiblesBalanceConverter.Input(
                    status = status,
                    appCurrency = appCurrency,
                    isBalanceHidden = isBalanceHidden,
                ),
            )

            balance to actionsConverter.convert(status)
        }
            .onEach { (balance, actions) ->
                uiState.update { state -> state.copy(balance = balance, actions = actions) }
            }
            .launchIn(modelScope)
    }

    private fun observeCollectiblesStatus() {
        collectiblesAccountRepository.getStatus(params.userWalletId)
            .map { record ->
                relinkConverter.convert(
                    CollectiblesRelinkConverter.Input(record = record, isLoading = isRelinkLoading()),
                )
            }
            .onEach { relink -> uiState.update { state -> state.copy(relink = relink) } }
            .launchIn(modelScope)
    }

    private fun refreshRegion() {
        modelScope.launch {
            val regionStatus = getRegionStatusUseCase(params.userWalletId, skipCache = true)
            val status = when (regionStatus) {
                is CollectiblesRegionStatus.Unknown -> regionStatus.lastKnown ?: return@launch
                else -> regionStatus
            }

            val description = if (status is CollectiblesRegionStatus.Restricted) {
                if (uiState.value.regionRestrictionDescription == null) {
                    analyticsEventHandler.send(
                        CollectiblesAnalyticsEvent.RegionRestrictionsShown(
                            status.countryCode,
                            RegionRestrictionSource.Main,
                        ),
                    )
                }

                regionRestrictionDescription(status.countryCode)
            } else {
                null
            }

            uiState.update { state -> state.copy(regionRestrictionDescription = description) }
        }
    }

    private fun buildInitialState(): CollectiblesMainUM {
        return CollectiblesMainUM(
            title = TextReference.Res(R.string.collectibles_main_title),
            balance = balanceConverter.convert(
                CollectiblesBalanceConverter.Input(
                    status = CollectiblesAccountStatusValue.Loading,
                    appCurrency = AppCurrency.Default,
                    isBalanceHidden = false,
                ),
            ),
            actions = actionsConverter.convert(CollectiblesAccountStatusValue.Loading),
            collection = CollectiblesMainUM.CollectionUM(
                subtitle = TextReference.Res(R.string.collectibles_account_collection_row_subtitle),
                title = TextReference.Res(R.string.collectibles_account_collection_row_title),
                onClick = ::onCollectionClick,
            ),
            regionRestrictionDescription = null,
            relink = CollectiblesMainUM.RelinkUM.Hidden,
            pendingPacks = persistentListOf(),
            menu = menuConverter.convert(Unit),
            isBalanceRefreshing = false,
        )
    }

    fun onRefresh() {
        observePendingPacks()
        refreshRegion()
        modelScope.launch {
            uiState.update { state -> state.copy(isBalanceRefreshing = true) }

            collectiblesAccountStatusFetcher(CollectiblesAccountStatusFetcher.Params(params.userWalletId))
                .onLeft { error -> TangemLogger.e("Unable to refresh the collectibles account balance", error) }

            uiState.update { state -> state.copy(isBalanceRefreshing = false) }
        }
    }

    private fun onMenuClick() {
        uiState.update { state -> state.copy(menu = state.menu.copy(isShown = true)) }
    }

    private fun onMenuDismiss() {
        uiState.update { state -> state.copy(menu = state.menu.copy(isShown = false)) }
    }

    private fun onMenuItemClick(item: CollectiblesMenuItem) {
        when (item) {
            CollectiblesMenuItem.ACTIVITY_LOG -> onActivityLogClick()
            CollectiblesMenuItem.HOW_IT_WORKS -> onHowItWorksClick()
            CollectiblesMenuItem.GET_ASSISTANCE -> onGetAssistanceClick()
        }
    }

    private fun onHowItWorksClick() {
        onMenuDismiss()
        router.push(CollectiblesRoute.Stories)
    }

    fun onBackClick() {
        router.pop()
    }

    private fun onAddFundsClick() {
        if (addFundsJobHolder.isActive) return

        modelScope.launch {
            val status = getRegionStatusUseCase(params.userWalletId)
            val isAllowed = handleRegionStatus(status) { countryCode ->
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.RegionRestrictionsShown(countryCode, RegionRestrictionSource.Funding),
                )
                bottomSheetNavigation.activate(CollectiblesMainBottomSheetConfig.RegionRestricted(countryCode))
            }
            if (!isAllowed) return@launch

            bottomSheetNavigation.activate(CollectiblesMainBottomSheetConfig.TopUp)
        }.saveIn(addFundsJobHolder)
    }

    fun onDismissBottomSheet() {
        bottomSheetNavigation.dismiss()
    }

    fun onFromTangemWalletClick() {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.AddFundsClicked(ReceiveMethod.Wallet))
        val vault = vaultStatus ?: return sendUnknownErrorMessage()

        bottomSheetNavigation.dismiss()
        router.push(
            SwapFeatureEntry(
                userWalletId = params.userWalletId,
                fromCryptoCurrency = vault.usdcToken,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.TO,
                screenSource = AnalyticsParam.ScreensSources.Collectibles.value,
                accountFlow = SwapFeatureEntry.AccountFlow.CollectiblesTopUp,
            ),
        )
    }

    private fun sendUnknownErrorMessage() {
        messageSender.send(SnackbarMessage(message = resourceReference(R.string.common_unknown_error)))
    }

    fun onFromAnotherWalletClick() {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.AddFundsClicked(ReceiveMethod.ExternalWallet))
        val vault = vaultStatus ?: return sendUnknownErrorMessage()

        modelScope.launch {
            bottomSheetNavigation.activate(
                CollectiblesMainBottomSheetConfig.Receive(
                    config = CollectiblesReceiveConfigFactory.create(
                        vault = vault,
                        userWalletId = params.userWalletId,
                        viewedWarnings = getViewedTokenReceiveWarningUseCase(),
                    ),
                ),
            )
        }
    }

    private fun onWithdrawalClick() {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.WithdrawalClicked())
        val vault = vaultStatus ?: return sendUnknownErrorMessage()

        router.push(
            SwapFeatureEntry(
                userWalletId = params.userWalletId,
                fromCryptoCurrency = vault.usdcToken,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
                screenSource = AnalyticsParam.ScreensSources.Collectibles.value,
                accountFlow = SwapFeatureEntry.AccountFlow.CollectiblesWithdraw,
            ),
        )
    }

    private fun onCollectionClick() {
        router.push(CollectiblesRoute.Inventory)
    }

    private fun onActivityLogClick() {
        onMenuDismiss()
        router.push(CollectiblesRoute.ActivityLog)
    }

    private fun onGetAssistanceClick() {
        onMenuDismiss()
        openSupportChat(failedTxId = null)
    }

    private fun onFailedPackAssistanceClick(txId: String) {
        analyticsEventHandler.send(
            CollectiblesAnalyticsEvent.GetAssistanceScreenOpened(
                SupportSource.FailedOpenPack,
                ActivityType.PurchasePack,
            ),
        )
        openSupportChat(failedTxId = txId)
    }

    private fun openSupportChat(failedTxId: String?) {
        modelScope.launch {
            supportChatRouteFactory.create(userWalletId = params.userWalletId, failedTxId = failedTxId)
                ?.let { route -> router.push(route) }
        }
    }

    private fun isRelinkLoading(): Boolean {
        return (uiState.value.relink as? CollectiblesMainUM.RelinkUM.Shown)?.isLoading == true
    }

    private fun onRelinkClick() {
        if (isRelinkLoading()) return

        analyticsEventHandler.send(CollectiblesAnalyticsEvent.RelinkAccountClicked())
        setRelinkLoading(true)

        modelScope.launch {
            val userWallet = userWalletsListRepository.getSyncOrNull(params.userWalletId)

            if (userWallet == null) {
                onRelinkFailed()
            } else {
                createOrReactivateCollectiblesAccountUseCase(userWallet).onLeft(::onVaultActionFailed)
            }

            setRelinkLoading(false)
        }
    }

    private fun setRelinkLoading(isLoading: Boolean) {
        uiState.update { state ->
            val relink = state.relink as? CollectiblesMainUM.RelinkUM.Shown ?: return@update state
            state.copy(relink = relink.copy(isLoading = isLoading))
        }
    }

    private fun onVaultActionFailed(failure: CollectiblesAccountError) {
        // A card refusal is already on the NFC sheet, and a cancellation is the user's own choice: neither needs one
        if (failure is CollectiblesAccountError.CardError || failure is CollectiblesAccountError.Cancelled) return

        onRelinkFailed()
    }

    private fun onRelinkFailed() {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Relink))
        sendUnknownErrorMessage()
    }
}