package com.tangem.feature.wallet.child.wallet.model.intents

import arrow.core.getOrElse
import com.tangem.common.ui.notifications.NotificationId
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic.ButtonSupport
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.review.ReviewManager
import com.tangem.core.navigation.url.AppStoreOpener
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.assetsdiscovery.analytics.AssetsDiscoveryAnalyticsEvent
import com.tangem.domain.assetsdiscovery.usecase.AcknowledgeAssetsDiscoveryCompletionUseCase
import com.tangem.domain.card.SetCardWasScannedUseCase
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusFetcher
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.hotwallet.CloseHotWalletUpgradeBannerUseCase
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.requireColdWallet
import com.tangem.domain.networks.multi.MultiNetworkStatusFetcher
import com.tangem.domain.notifications.SetShouldShowNotificationUseCase
import com.tangem.domain.notifications.repository.NotificationsRepository
import com.tangem.domain.quotes.multi.MultiQuoteStatusFetcher
import com.tangem.domain.settings.NeverToSuggestRateAppUseCase
import com.tangem.domain.settings.RemindToRateAppLaterUseCase
import com.tangem.domain.staking.StakingIdFactory
import com.tangem.domain.staking.multi.MultiStakingBalanceFetcher
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.domain.tokens.model.details.NavigationAction
import com.tangem.domain.wallets.usecase.*
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.yield.supply.usecase.YieldSupplySetShouldShowMainPromoUseCase
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.feature.wallet.link.WalletLinkAnalyticsEvent
import com.tangem.feature.wallet.presentation.wallet.analytics.WalletScreenAnalyticsEvent
import com.tangem.feature.wallet.presentation.wallet.analytics.WalletScreenAnalyticsEvent.MainScreen
import com.tangem.feature.wallet.presentation.wallet.state.WalletLinkProgressHolder
import com.tangem.feature.wallet.presentation.wallet.state.WalletStateController
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletEvent
import com.tangem.feature.wallet.presentation.wallet.state.utils.WalletEventSender
import com.tangem.feature.wallet.presentation.wallet.utils.ScreenLifecycleProvider
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.features.forceupdate.ExternalForceUpdateAnalyticsEvents
import com.tangem.features.hotwallet.HardwareUpgradeLauncher
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.pushnotifications.api.analytics.PushNotificationAnalyticEvents
import com.tangem.features.welcome.unlock.UnlockWalletErrorHandler
import com.tangem.features.welcome.unlock.handle
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.tangem.core.res.R as CoreResR

@Suppress("TooManyFunctions")
internal interface WalletWarningsClickIntents {

    fun onAddBackupCardClick()

    fun onCloreMigrationClick(cryptoCurrencyStatus: CryptoCurrencyStatus)

    fun onCloseAlreadySignedHashesWarningClick()

    fun onGenerateMissedAddressesClick(
        userWalletId: UserWalletId,
        missedAddressCurrencies: List<CryptoCurrency>,
        isCollectiblesOwnerKeyMissing: Boolean,
    )

    fun onOpenUnlockWalletsBottomSheetClick()

    fun onLikeAppClick()

    fun onDislikeAppClick()

    fun onCloseRateAppWarningClick()

    fun onSupportClick()

    fun onSoftUpdateClick()

    fun onBackupErrorClick()

    fun onNoteMigrationButtonClick(url: String)

    fun onAllowPermissions()

    fun onDenyPermissions()

    fun onFinishWalletActivationClick(isBackupExists: Boolean)

    fun onUpgradeHotWalletClick(userWalletId: UserWalletId)

    fun onPermanentUpgradeBannerClick(userWalletId: UserWalletId)

    fun onCloseUpgradeBannerClick(userWalletId: UserWalletId)

    fun onDismissAssetsDiscoveryNotification(userWalletId: UserWalletId)

    fun onAssetsDiscoveryManageClick(userWalletId: UserWalletId)

    fun onYieldBoostBannerClick(userWalletId: UserWalletId)

    fun onDismissYieldBoostBanner(userWalletId: UserWalletId)

    fun onLinkWalletClick(userWallet: UserWallet)
}

@Suppress("LargeClass", "LongParameterList", "TooManyFunctions")
@ModelScoped
internal class WalletWarningsClickIntentsImplementor @Inject constructor(
    private val stateHolder: WalletStateController,
    private val walletEventSender: WalletEventSender,
    private val deriveCurrencyAndOwnerKeysUseCase: DeriveCurrencyAndOwnerKeysUseCase,
    private val setCardWasScannedUseCase: SetCardWasScannedUseCase,
    private val neverToSuggestRateAppUseCase: NeverToSuggestRateAppUseCase,
    private val remindToRateAppLaterUseCase: RemindToRateAppLaterUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val nonBiometricUnlockWalletUseCase: NonBiometricUnlockWalletUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val forceUpdateAnalyticsEvents: ExternalForceUpdateAnalyticsEvents,
    private val unlockWalletErrorHandler: UnlockWalletErrorHandler,
    private val dispatchers: CoroutineDispatcherProvider,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val appStoreOpener: AppStoreOpener,
    private val multiNetworkStatusFetcher: MultiNetworkStatusFetcher,
    private val multiQuoteStatusFetcher: MultiQuoteStatusFetcher,
    private val multiStakingBalanceFetcher: MultiStakingBalanceFetcher,
    private val stakingIdFactory: StakingIdFactory,
    private val navigationRouter: Router,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val setShouldShowNotificationUseCase: SetShouldShowNotificationUseCase,
    private val notificationsRepository: NotificationsRepository,
    private val uiMessageSender: UiMessageSender,
    private val reviewManager: ReviewManager,
    private val closeHotWalletUpgradeBannerUseCase: CloseHotWalletUpgradeBannerUseCase,
    private val acknowledgeAssetsDiscoveryCompletionUseCase: AcknowledgeAssetsDiscoveryCompletionUseCase,
    private val yieldSupplySetShouldShowMainPromoUseCase: YieldSupplySetShouldShowMainPromoUseCase,
    private val hardwareUpgradeLauncher: HardwareUpgradeLauncher,
    private val screenLifecycleProvider: ScreenLifecycleProvider,
    private val collectiblesAccountStatusFetcher: CollectiblesAccountStatusFetcher,
    private val collectiblesFeatureToggles: CollectiblesFeatureToggles,
    private val linkWalletToDeviceUseCase: LinkWalletToDeviceUseCase,
    private val walletLinkProgressHolder: WalletLinkProgressHolder,
) : BaseWalletClickIntents(), WalletWarningsClickIntents {

    override fun onAddBackupCardClick() {
        analyticsEventHandler.send(MainScreen.NoticeBackupYourWalletTapped())

        prepareAndStartOnboardingProcess()
    }

    override fun onCloreMigrationClick(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        val userWallet = getSelectedUserWallet() ?: return

        router.openTokenDetails(
            userWalletId = userWallet.walletId,
            currencyStatus = cryptoCurrencyStatus,
            navigationAction = NavigationAction.CloreMigration,
        )
    }

    private fun prepareAndStartOnboardingProcess() {
        modelScope.launch(dispatchers.main) {
            getSelectedUserWallet()?.requireColdWallet()?.let { coldWallet ->
                router.openOnboardingScreen(
                    scanResponse = coldWallet.scanResponse,
                    continueBackup = true,
                )
            }
        }
    }

    override fun onCloseAlreadySignedHashesWarningClick() {
        modelScope.launch(dispatchers.main) {
            val userWallet = getSelectedUserWallet() ?: return@launch

            if (userWallet is UserWallet.Cold) {
                setCardWasScannedUseCase(cardId = userWallet.cardId)
            }
        }
    }

    override fun onGenerateMissedAddressesClick(
        userWalletId: UserWalletId,
        missedAddressCurrencies: List<CryptoCurrency>,
        isCollectiblesOwnerKeyMissing: Boolean,
    ) {
        analyticsEventHandler.send(MainScreen.NoticeScanYourCardTapped())

        if (isCollectiblesOwnerKeyMissing) {
            analyticsEventHandler.send(WalletScreenAnalyticsEvent.CollectiblesSyncAddressesClicked())
        }

        modelScope.launch {
            deriveCurrencyAndOwnerKeysUseCase(
                userWalletId = userWalletId,
                currencies = missedAddressCurrencies,
            ).fold(
                ifLeft = { TangemLogger.e("Failed to derive public keys", it) },
                ifRight = { outcome ->
                    when (outcome) {
                        DerivationOutcome.NOTHING_DERIVED -> uiMessageSender.send(Dialogs.wrongWalletTapped())
                        DerivationOutcome.DERIVED,
                        DerivationOutcome.NOTHING_MISSING,
                        -> coroutineScope {
                            launch {
                                fetchCryptoCurrencies(userWalletId = userWalletId, currencies = missedAddressCurrencies)
                            }
                            launch {
                                refreshCollectiblesAccount(userWalletId = userWalletId)
                            }
                        }
                    }
                },
            )
        }
    }

    override fun onOpenUnlockWalletsBottomSheetClick() {
        analyticsEventHandler.send(MainScreen.WalletUnlockTapped())

        modelScope.launch {
            userWalletsListRepository.unlockAllWallets()
                .onLeft {
                    val selectedUserWalletId = stateHolder.getSelectedWalletId()
                    nonBiometricUnlockWalletUseCase(selectedUserWalletId, AnalyticsParam.ScreensSources.Main)
                        .onLeft { error ->
                            unlockWalletErrorHandler.handle(
                                error = error,
                                isFromUnlockAll = true,
                                showMessage = uiMessageSender::send,
                            )
                        }
                }
        }
    }

    override fun onLikeAppClick() {
        analyticsEventHandler.send(MainScreen.NoticeRateAppButton(AnalyticsParam.RateApp.Liked))

        modelScope.launch(dispatchers.main) {
            neverToSuggestRateAppUseCase()
        }
        reviewManager.request(onUnavailable = appStoreOpener::openStorePage)
    }

    override fun onDislikeAppClick() {
        analyticsEventHandler.send(MainScreen.NoticeRateAppButton(AnalyticsParam.RateApp.Disliked))

        modelScope.launch(dispatchers.main) {
            neverToSuggestRateAppUseCase()

            val userWallet = getSelectedUserWallet() ?: return@launch
            val cardInfo = getWalletMetaInfoUseCase(userWallet.walletId).getOrNull() ?: return@launch

            analyticsEventHandler.send(ButtonSupport(source = AnalyticsParam.ScreensSources.Main))
            sendFeedbackEmailUseCase(type = FeedbackEmailType.RateCanBeBetter(walletMetaInfo = cardInfo))
        }
    }

    override fun onCloseRateAppWarningClick() {
        analyticsEventHandler.send(MainScreen.NoticeRateAppButton(AnalyticsParam.RateApp.Closed))

        modelScope.launch(dispatchers.main) {
            remindToRateAppLaterUseCase()
        }
    }

    override fun onSupportClick() {
        val userWallet = getSelectedUserWallet() ?: return

        modelScope.launch {
            val metaInfo = getWalletMetaInfoUseCase(userWallet.walletId).getOrNull() ?: return@launch
            analyticsEventHandler.send(ButtonSupport(source = AnalyticsParam.ScreensSources.Main))
            sendFeedbackEmailUseCase(type = FeedbackEmailType.DirectUserRequest(walletMetaInfo = metaInfo))
        }
    }

    override fun onSoftUpdateClick() {
        analyticsEventHandler.send(forceUpdateAnalyticsEvents.softUpdateButtonClicked())
        appStoreOpener.openStorePage()
    }

    override fun onBackupErrorClick() {
        val userWallet = getSelectedUserWallet() ?: return

        modelScope.launch {
            val metaInfo = getWalletMetaInfoUseCase(userWallet.walletId).getOrNull() ?: return@launch
            analyticsEventHandler.send(ButtonSupport(source = AnalyticsParam.ScreensSources.Main))
            sendFeedbackEmailUseCase(type = FeedbackEmailType.BackupProblem(walletMetaInfo = metaInfo))
        }
    }

    override fun onNoteMigrationButtonClick(url: String) {
        analyticsEventHandler.send(MainScreen.NotePromoButton())
        modelScope.launch(dispatchers.main) {
            router.openUrl(url)
        }
    }

    override fun onFinishWalletActivationClick(isBackupExists: Boolean) {
        analyticsEventHandler.send(MainScreen.ButtonFinalizeActivation())
        val userWalletId = stateHolder.getSelectedWalletId()
        val route = if (isBackupExists) {
            HotWalletFeatureEntry.WalletActivation(userWalletId = userWalletId, isBackupExists = true)
        } else {
            HotWalletFeatureEntry.WalletBackup(
                userWalletId = userWalletId,
                isColdWalletOptionShown = true,
            )
        }

        navigationRouter.push(route)
    }

    override fun onAllowPermissions() {
        analyticsEventHandler.send(WalletScreenAnalyticsEvent.PushBannerPromo.ButtonAllowPush())
        walletEventSender.send(
            event = WalletEvent.RequestPushPermissions(
                onAllow = {
                    modelScope.launch {
                        updateSubscribeOnPushPermissions(true)
                        analyticsEventHandler.send(
                            PushNotificationAnalyticEvents.PermissionStatus(isAllowed = true),
                        )
                    }
                },
                onDeny = {
                    modelScope.launch {
                        updateSubscribeOnPushPermissions(false)
                        analyticsEventHandler.send(
                            PushNotificationAnalyticEvents.PermissionStatus(isAllowed = false),
                        )
                    }
                },
            ),
        )
    }

    override fun onDenyPermissions() {
        modelScope.launch {
            analyticsEventHandler.send(WalletScreenAnalyticsEvent.PushBannerPromo.ButtonLaterPush())
            updateSubscribeOnPushPermissions(false)
        }
    }

    private suspend fun updateSubscribeOnPushPermissions(shouldAllow: Boolean) {
        notificationsRepository.setUserAllowToSubscribeOnPushNotifications(shouldAllow)
        setShouldShowNotificationUseCase(
            key = NotificationId.EnablePushesReminderNotification.key,
            value = false,
        )
    }

    /** The sync may have derived the collectibles owner key, which is what the account was waiting for */
    private suspend fun refreshCollectiblesAccount(userWalletId: UserWalletId) {
        if (!collectiblesFeatureToggles.isCollectiblesEnabled) return

        collectiblesAccountStatusFetcher(CollectiblesAccountStatusFetcher.Params(userWalletId = userWalletId))
            .onLeft { TangemLogger.e("Unable to refresh the collectibles account: $it") }
    }

    private suspend fun fetchCryptoCurrencies(userWalletId: UserWalletId, currencies: List<CryptoCurrency>) {
        coroutineScope {
            listOf(
                async {
                    multiNetworkStatusFetcher(
                        params = MultiNetworkStatusFetcher.Params(
                            userWalletId = userWalletId,
                            networks = currencies.map(CryptoCurrency::network).toSet(),
                        ),
                    )
                        .onLeft { TangemLogger.e("Unable to fetch networks: $it") }
                },
                async {
                    multiQuoteStatusFetcher(
                        params = MultiQuoteStatusFetcher.Params(
                            currenciesIds = currencies.mapNotNull { it.id.rawCurrencyId }.toSet(),
                            appCurrencyId = null,
                        ),
                    )
                        .onLeft { TangemLogger.e("Unable to fetch quotes: $it") }
                },
                async {
                    val stakingIds = currencies.mapNotNullTo(hashSetOf()) {
                        stakingIdFactory.create(userWalletId = userWalletId, cryptoCurrency = it).getOrNull()
                    }

                    multiStakingBalanceFetcher(
                        params = MultiStakingBalanceFetcher.Params(
                            userWalletId = userWalletId,
                            stakingIds = stakingIds,
                        ),
                    )
                        .onLeft { TangemLogger.e("Unable to fetch yield balances: $it") }
                },
            )
                .awaitAll()
        }
    }

    private fun getSelectedUserWallet(): UserWallet? {
        val userWalletId = stateHolder.getSelectedWalletId()
        return getUserWalletUseCase(userWalletId).getOrElse { error ->
            TangemLogger.e(
                """
                    Unable to get user wallet
                    |- ID: $userWalletId
                    |- Exception: $error
                """.trimIndent(),
            )

            null
        }
    }

    override fun onUpgradeHotWalletClick(userWalletId: UserWalletId) {
        analyticsEventHandler.send(MainScreen.ButtonUpgrade())
        launchHardwareUpgrade(userWalletId, HotWalletFeatureEntry.WalletHardwareBackup.Source.UPGRADE_BANNER)
    }

    override fun onPermanentUpgradeBannerClick(userWalletId: UserWalletId) {
        launchHardwareUpgrade(userWalletId, HotWalletFeatureEntry.WalletHardwareBackup.Source.PERMANENT_BANNER)
    }

    private fun launchHardwareUpgrade(
        userWalletId: UserWalletId,
        source: HotWalletFeatureEntry.WalletHardwareBackup.Source,
    ) {
        modelScope.launch(dispatchers.main) {
            // Whichever ends first: a slow experiment fetch must not navigate once the user has left the screen.
            merge(
                flow { emit(hardwareUpgradeLauncher.launch(userWalletId, source)) },
                screenLifecycleProvider.isBackgroundState.filter { isBackground -> isBackground }.map { },
            ).first()
        }
    }

    override fun onCloseUpgradeBannerClick(userWalletId: UserWalletId) {
        modelScope.launch(dispatchers.main) {
            val userWallet = getUserWalletUseCase(userWalletId).getOrNull()
            if (userWallet is UserWallet.Hot) {
                closeHotWalletUpgradeBannerUseCase(userWalletId)
            }
        }
    }

    override fun onDismissAssetsDiscoveryNotification(userWalletId: UserWalletId) {
        analyticsEventHandler.send(AssetsDiscoveryAnalyticsEvent.ButtonCloseBanner())
        acknowledgeAssetsDiscoveryCompletionUseCase(userWalletId)
    }

    override fun onAssetsDiscoveryManageClick(userWalletId: UserWalletId) {
        analyticsEventHandler.send(AssetsDiscoveryAnalyticsEvent.ButtonManageTokens())
        acknowledgeAssetsDiscoveryCompletionUseCase(userWalletId)
        router.openManageTokensScreen(
            AccountId.forMainCryptoPortfolio(userWalletId),
        )
    }

    override fun onYieldBoostBannerClick(userWalletId: UserWalletId) {
        navigationRouter.push(
            StoriesFeatureEntry(
                storyId = StoryContentIds.STORY_FIRST_TIME_YIELD_PROMO.id,
                nextScreen = FeedFeatureEntry.Earn(preselectedEarnType = PreselectedEarnType.Yield),
                screenSource = "YieldMainBanner",
                shouldMarkAsSeenOnClose = false,
            ),
        )
    }

    override fun onDismissYieldBoostBanner(userWalletId: UserWalletId) {
        modelScope.launch {
            yieldSupplySetShouldShowMainPromoUseCase(shouldShow = false)
        }
    }

    /** On success the banner goes away by itself: the link status flow re-emits and the banner condition is false. */
    override fun onLinkWalletClick(userWallet: UserWallet) {
        if (!walletLinkProgressHolder.tryStart(userWallet.walletId)) return
        analyticsEventHandler.send(WalletLinkAnalyticsEvent.ButtonLinkWallet())

        modelScope.launch {
            val result = try {
                linkWalletToDeviceUseCase(userWallet)
            } finally {
                walletLinkProgressHolder.finish(userWallet.walletId)
            }

            result.onRight { isNewLink ->
                if (isNewLink) {
                    analyticsEventHandler.send(
                        WalletLinkAnalyticsEvent.WalletLinked(source = WalletLinkAnalyticsEvent.Source.Banner),
                    )
                }
            }
            result.onLeft { error ->
                if (error is WalletLinkError.Cancelled) analyticsEventHandler.send(WalletLinkAnalyticsEvent.Canceled())
                if (error is WalletLinkError.Failed) {
                    analyticsEventHandler.send(
                        WalletLinkAnalyticsEvent.WalletRegistrationFailed(
                            userWallet = userWallet,
                            error = error,
                            source = WalletLinkAnalyticsEvent.Source.Banner,
                        ),
                    )
                }
                if (error !is WalletLinkError.Cancelled && error !is WalletLinkError.WrongCard) {
                    uiMessageSender.send(
                        DialogMessage(
                            title = resourceReference(CoreResR.string.common_something_went_wrong),
                            message = resourceReference(CoreResR.string.common_try_again_later),
                        ),
                    )
                }
            }
        }
    }
}