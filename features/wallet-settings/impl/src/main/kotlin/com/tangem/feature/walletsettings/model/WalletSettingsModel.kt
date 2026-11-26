package com.tangem.feature.walletsettings.model

import arrow.core.Either
import arrow.core.getOrElse
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.AnalyticsParam.OnOffState.Off
import com.tangem.core.analytics.models.AnalyticsParam.OnOffState.On
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.settings.SettingsManager
import com.tangem.core.ui.components.bottomsheets.message.*
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.bottomSheetMessage
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.assetsdiscovery.usecase.StartAssetsDiscoveryUseCase
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.cloudbackup.usecase.GetCloudBackupStateUseCase
import com.tangem.domain.cloudbackup.usecase.GetCloudBackupStatusUseCase
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.jointaccount.polling.JointAccountPollingCoordinator
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.nft.DisableWalletNFTUseCase
import com.tangem.domain.nft.EnableWalletNFTUseCase
import com.tangem.domain.nft.GetWalletNFTEnabledUseCase
import com.tangem.domain.notifications.repository.NotificationsRepository
import com.tangem.domain.sociallogin.SocialLoginFeatureToggles
import com.tangem.domain.sociallogin.models.SocialLoginProvider
import com.tangem.domain.sociallogin.usecase.IsSocialBackupCompletedUseCase
import com.tangem.domain.wallets.analytics.Settings
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.domain.wallets.analytics.toAnalyticsState
import com.tangem.domain.wallets.usecase.*
import com.tangem.feature.referral.api.ReferralFeatureEntry
import com.tangem.feature.walletsettings.component.WalletSettingsComponent
import com.tangem.feature.walletsettings.entity.*
import com.tangem.feature.walletsettings.impl.R
import com.tangem.feature.walletsettings.utils.AccountItemsDelegate
import com.tangem.feature.walletsettings.utils.AccountListSortingSaver
import com.tangem.feature.walletsettings.utils.ItemsBuilder
import com.tangem.feature.walletsettings.utils.WalletCardItemDelegate
import com.tangem.features.account.AccountFeatureEntry
import com.tangem.features.hotwallet.HardwareUpgradeLauncher
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.hotwallet.HotWalletFeatureToggles
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.JointAccountFeatureToggles
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.LimitSource
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry.ManageTokens.Source
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.pushnotifications.api.analytics.PushNotificationAnalyticEvents
import com.tangem.features.pushnotificationsettings.component.PushNotificationSettingsFeatureEntry
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.store.features.cardsettings.api.CardSettingsFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.mutate
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class WalletSettingsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val deleteWalletUseCase: DeleteWalletUseCase,
    private val itemsBuilder: ItemsBuilder,
    private val accountItemsDelegate: AccountItemsDelegate,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val trackingContextProxy: TrackingContextProxy,
    walletCardItemDelegateFactory: WalletCardItemDelegate.Factory,
    private val isDemoCardUseCase: IsDemoCardUseCase,
    getWalletNFTEnabledUseCase: GetWalletNFTEnabledUseCase,
    private val enableWalletNFTUseCase: EnableWalletNFTUseCase,
    private val disableWalletNFTUseCase: DisableWalletNFTUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val setNotificationsEnabledUseCase: SetNotificationsEnabledUseCase,
    private val settingsManager: SettingsManager,
    private val notificationsRepository: NotificationsRepository,
    private val unlockHotWalletContextualUseCase: UnlockHotWalletContextualUseCase,
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase,
    private val singleAccountListSupplier: SingleAccountListSupplier,
    private val jointAccountPollingCoordinator: JointAccountPollingCoordinator,
    private val accountListSortingSaver: AccountListSortingSaver,
    private val startAssetsDiscoveryUseCase: StartAssetsDiscoveryUseCase,
    private val jointAccountFeatureToggles: JointAccountFeatureToggles,
    private val hotWalletFeatureToggles: HotWalletFeatureToggles,
    private val socialLoginFeatureToggles: SocialLoginFeatureToggles,
    private val getCloudBackupStateUseCase: GetCloudBackupStateUseCase,
    private val getCloudBackupStatusUseCase: GetCloudBackupStatusUseCase,
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase,
    private val isSocialBackupCompletedUseCase: IsSocialBackupCompletedUseCase,
    private val hardwareUpgradeLauncher: HardwareUpgradeLauncher,
) : Model() {

    val params: WalletSettingsComponent.Params = paramsContainer.require()
    val dialogNavigation = SlotNavigation<DialogConfig>()
    val bottomSheetNavigation: SlotNavigation<WalletSettingsBSConfig> = SlotNavigation()

    private val upgradeJobHolder = JobHolder()
    private val forgetWalletJobHolder = JobHolder()

    private val isJointAccountEnabled: Boolean
        get() = jointAccountFeatureToggles.isJointAccountEnabled

    private val walletCardItemDelegate = walletCardItemDelegateFactory.create(
        dialogNavigation = dialogNavigation,
        onUpgradeHotWalletClick = ::onUpgradeWalletClick,
    )

    val state: MutableStateFlow<WalletSettingsUM> = MutableStateFlow(
        value = WalletSettingsUM(
            popBack = router::pop,
            items = persistentListOf(),
            hasRequestPushNotificationsPermission = false,
            onPushNotificationPermissionGranted = ::onPushNotificationPermissionGranted,
            isWalletBackedUp = true,
            isWalletUpgradeDismissed = false,
            accountReorderUM = AccountReorderUM(
                isDragEnabled = false,
                onMove = ::onAccountReorder,
                onDragStopped = ::onAccountDragStopped,
            ),
        ),
    )

    private val isResumed = MutableStateFlow(false)

    init {
        getUserWalletUseCase.invoke(params.userWalletId).onRight { wallet ->
            trackingContextProxy.addContext(wallet)
            modelScope.launch {
                val accountsCount = if (isAccountsModeEnabledUseCase.invokeSync()) {
                    singleAccountListSupplier(wallet.walletId)
                        .first()
                        .accounts
                        .size
                } else {
                    null
                }
                val event = WalletSettingsAnalyticEvents.WalletSettingsScreenOpened(accountsCount)
                analyticsEventHandler.send(event)
            }
        }

        fun combineUI(wallet: UserWallet) = combine(
            flow = getWalletNFTEnabledUseCase.invoke(params.userWalletId)
                .distinctUntilChanged()
                .conflate(),
            flow2 = walletCardItemDelegate.cardItemFlow(wallet),
            flow3 = accountItemsDelegate.loadAccount(
                wallet = wallet,
                onAddAccountClick = ::onAddAccountClick,
                pushRoute = ::pushRoute,
            ),
            flow4 = isWalletBackedUpUseCase.flow(wallet),
            flow5 = isSocialWalletFlow(wallet),
        ) { nftEnabled, cardItem, accountList, isWalletBackedUp, isSocialWallet ->
            state.update { value ->
                value.copy(
                    items = buildItems(
                        userWallet = wallet,
                        isWalletBackedUp = isWalletBackedUp,
                        isSocialWallet = isSocialWallet,
                        cardItem = cardItem,
                        isNFTEnabled = nftEnabled,
                        accountList = accountList,
                    ),
                    accountReorderUM = AccountReorderUM(
                        isDragEnabled = accountList.hasReorderableAccounts(),
                        onMove = ::onAccountReorder,
                        onDragStopped = ::onAccountDragStopped,
                    ),
                    isWalletBackedUp = isWalletBackedUp,
                )
            }
        }
        getUserWalletUseCase.invokeFlow(params.userWalletId)
            .distinctUntilChanged()
            .filterIsInstance<Either.Right<UserWallet>>()
            .flatMapLatest { combineUI(it.value) }
            .launchIn(modelScope)

        subscribeJointAccountPolling()
    }

    /**
     * The backend does not push joint account changes, so the accounts list polls while the screen is on top —
     * only for a wallet that has a joint account, as a wallet gets one through this device alone.
     */
    private fun subscribeJointAccountPolling() {
        val hasJointAccount = singleAccountListSupplier(params.userWalletId)
            .map { accountList -> accountList.accounts.any { it is Account.Joint } }

        combine(isResumed, hasJointAccount) { resumed, hasJoint -> resumed && hasJoint }
            .distinctUntilChanged()
            .flatMapLatest { isPolling ->
                if (isPolling) jointAccountPollingCoordinator.poll(walletId = params.userWalletId) else emptyFlow()
            }
            .launchIn(modelScope)
    }

    fun onResume() {
        isResumed.value = true
    }

    override fun onDestroy() {
        super.onDestroy()
        trackingContextProxy.removeContext()
    }

    private fun isSocialWalletFlow(wallet: UserWallet): Flow<Boolean> = when (wallet) {
        is UserWallet.Cold -> flowOf(false)
        is UserWallet.Hot -> isSocialBackupCompletedUseCase.flow(wallet.walletId)
    }

    private fun buildItems(
        userWallet: UserWallet,
        isWalletBackedUp: Boolean,
        isSocialWallet: Boolean,
        cardItem: WalletSettingsItemUM.CardBlock,
        isNFTEnabled: Boolean,
        accountList: List<WalletSettingsAccountsUM>,
    ): PersistentList<WalletSettingsItemUM> {
        val isAccountsFeatureEnabled = accountItemsDelegate.isAccountsSupported(userWallet)
        val isMultiCurrency = when (userWallet) {
            is UserWallet.Cold -> userWallet.isMultiCurrency
            is UserWallet.Hot -> true
        }
        return itemsBuilder.buildItems(
            userWallet = userWallet,
            isWalletBackedUp = isWalletBackedUp,
            isSocialWallet = isSocialWallet,
            cardItem = cardItem,
            isReferralAvailable = when (userWallet) {
                is UserWallet.Cold -> userWallet.cardTypesResolver.isTangemWallet()
                is UserWallet.Hot -> true
            },
            isLinkMoreCardsAvailable = when (userWallet) {
                is UserWallet.Cold -> userWallet.scanResponse.card.backupStatus == CardDTO.BackupStatus.NoBackup
                is UserWallet.Hot -> false
            },
            isManageTokensAvailable = if (isAccountsFeatureEnabled) {
                isMultiCurrency && accountList.count { it is WalletSettingsAccountsUM.Account } == 0
            } else {
                isMultiCurrency
            },
            isNFTFeatureEnabled = isMultiCurrency,
            isNFTEnabled = isNFTEnabled,
            onCheckedNFTChange = ::onCheckedNFTChange,
            forgetWallet = {
                onForgetWalletClick(userWallet)
            },
            onLogOutClick = ::onLogOutClick,
            onDeleteWalletClick = {
                if (userWallet is UserWallet.Hot) onDeleteWalletClick(userWallet)
            },
            onLinkMoreCardsClick = {
                when (userWallet) {
                    is UserWallet.Cold -> onLinkMoreCardsClick(scanResponse = userWallet.scanResponse)
                    is UserWallet.Hot -> Unit
                }
            },
            onReferralClick = { onReferralClick(userWallet) },
            onManageTokensClick = {
                analyticsEventHandler.send(Settings.ButtonManageTokens())
                pushRoute(
                    ManageTokensFeatureEntry.ManageTokens(
                        source = Source.SETTINGS,
                        accountId = AccountId.forMainCryptoPortfolio(userWalletId = userWallet.walletId),
                    ),
                )
            },
            onNotificationSettingsClick = ::onNotificationSettingsClick,
            onAccessCodeClick = { onAccessCodeClick(userWallet) },
            onBackupClick = ::onBackupClick,
            onCardSettingsClick = ::onCardSettingsClick,
            accountsUM = accountList,
        )
    }

    private fun onNotificationSettingsClick() {
        pushRoute(PushNotificationSettingsFeatureEntry(userWalletId = params.userWalletId))
    }

    private fun forgetWallet(onForgotten: () -> Unit = {}) {
        if (forgetWalletJobHolder.isActive) return
        upgradeJobHolder.cancel()

        modelScope.launch {
            val userWallet = getUserWalletUseCase(params.userWalletId)
                .getOrNull()

            if (userWallet is UserWallet.Hot) {
                startAssetsDiscoveryUseCase.cancel(params.userWalletId)
            }

            val hasUserWallets = deleteWalletUseCase(params.userWalletId).getOrElse { error ->
                TangemLogger.e("Unable to delete wallet: $error")

                messageSender.send(
                    message = SnackbarMessage(resourceReference(R.string.common_unknown_error)),
                )

                return@launch
            }

            onForgotten()

            if (hasUserWallets) {
                router.pop()
            } else {
                router.replaceAll(
                    IntroductionFeatureEntry(entryReason = IntroductionFeatureEntry.EntryReason.LastWalletForgotten),
                )
            }
        }.saveIn(forgetWalletJobHolder)
    }

    private fun pushRoute(route: FeatureEntry) {
        if (forgetWalletJobHolder.isActive) return
        router.push(route)
    }

    private fun onLinkMoreCardsClick(scanResponse: ScanResponse) {
        trackingContextProxy.addContext(scanResponse)

        pushRoute(
            OnboardingFeatureEntry(
                scanResponse = scanResponse,
                mode = OnboardingFeatureEntry.Mode.AddBackupWallet1,
            ),
        )
    }

    private fun onCheckedNFTChange(isChecked: Boolean) {
        modelScope.launch {
            if (isChecked) {
                enableWalletNFTUseCase.invoke(params.userWalletId)
            } else {
                disableWalletNFTUseCase.invoke(params.userWalletId)
            }
            analyticsEventHandler.send(
                WalletSettingsAnalyticEvents.NftToggleSwitch(
                    enabled = if (isChecked) On else Off,
                ),
            )
        }
    }

    private fun openPushSystemSettings() {
        settingsManager.openAppSettings()
    }

    private fun onPushNotificationPermissionGranted(isGranted: Boolean) {
        analyticsEventHandler.send(
            PushNotificationAnalyticEvents.PermissionStatus(
                isAllowed = isGranted,
                source = AnalyticsParam.ScreensSources.WalletSettings,
            ),
        )
        state.update { value ->
            value.copy(
                hasRequestPushNotificationsPermission = false,
            )
        }
        if (isGranted) {
            modelScope.launch {
                setNotificationsEnabledUseCase(params.userWalletId, true).onRight {
                    notificationsRepository.setNotificationsWasEnabledAutomatically(params.userWalletId.stringValue)
                    analyticsEventHandler.send(PushNotificationAnalyticEvents.NotificationsEnabled(true))
                }
            }
        } else {
            val message = DialogMessage(
                title = resourceReference(R.string.push_notifications_permission_alert_title),
                message = resourceReference(R.string.push_notifications_permission_alert_description),
                firstActionBuilder = {
                    EventMessageAction(
                        title = resourceReference(R.string.push_notifications_permission_alert_positive_button),
                        onClick = ::openPushSystemSettings,
                    )
                },
                secondActionBuilder = {
                    EventMessageAction(
                        title = resourceReference(R.string.push_notifications_permission_alert_negative_button),
                        onClick = { cancelAction() },
                    )
                },
            )

            messageSender.send(message)
        }
    }

    private fun onReferralClick(userWallet: UserWallet) {
        if (userWallet is UserWallet.Cold && isDemoCardUseCase(userWallet.cardId)) {
            messageSender.send(
                DialogMessage(message = resourceReference(R.string.alert_demo_feature_disabled)),
            )
        } else {
            pushRoute(ReferralFeatureEntry(userWallet.walletId))
        }
    }

    private fun onAccessCodeClick(userWallet: UserWallet) {
        if (userWallet is UserWallet.Hot) {
            val isCodeSet = userWallet.hotWalletId.authType != HotWalletId.AuthType.NoPassword
            analyticsEventHandler.send(WalletSettingsAnalyticEvents.ButtonAccessCode(isCodeSet))
            if (!state.value.isWalletBackedUp) {
                showMakeBackupAtFirstAlertBS(userWallet)
            } else {
                unlockWalletIfNeedAndProceed { _ ->
                    pushRoute(
                        route = HotWalletFeatureEntry.UpdateAccessCode(
                            userWalletId = params.userWalletId,
                            source = AnalyticsParam.ScreensSources.WalletSettings.value,
                        ),
                    )
                }
            }
        }
    }

    private fun onUpgradeWalletClick() {
        if (forgetWalletJobHolder.isActive) return

        modelScope.launch {
            hardwareUpgradeLauncher.launch(
                userWalletId = params.userWalletId,
                source = HotWalletFeatureEntry.WalletHardwareBackup.Source.WALLET_SETTINGS,
            )
        }.saveIn(upgradeJobHolder)
    }

    /** Drops a pending upgrade launch, so it doesn't navigate after the user has left the screen. */
    fun onPause() {
        isResumed.value = false
        upgradeJobHolder.cancel()
    }

    private fun onBackupClick() {
        analyticsEventHandler.send(WalletSettingsAnalyticEvents.ButtonBackup())
        pushRoute(
            HotWalletFeatureEntry.WalletBackup(
                userWalletId = params.userWalletId,
                isColdWalletOptionShown = false,
            ),
        )
    }

    private fun onCardSettingsClick() {
        pushRoute(CardSettingsFeatureEntry(params.userWalletId))
    }

    private fun showMakeBackupAtFirstAlertBS(userWallet: UserWallet.Hot) {
        modelScope.launch {
            analyticsEventHandler.send(
                event = WalletSettingsAnalyticEvents.NoticeBackupFirst(
                    source = AnalyticsParam.ScreensSources.WalletSettings.value,
                    action = WalletSettingsAnalyticEvents.NoticeBackupFirst.Action.AccessCode,
                    cloudBackupState = resolveCloudBackupState(userWallet),
                    isBackedUp = manualBackupState(userWallet.isBackedUp),
                    isSocialBackedUp = socialBackupState(),
                ),
            )
        }
        val message = bottomSheetMessage {
            infoBlock {
                icon(R.drawable.ic_passcode_lock_32) {
                    type = MessageBottomSheetUM.Icon.Type.Accent
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                }
                title = resourceReference(R.string.hw_backup_need_finish_first)
                body = resourceReference(R.string.hw_backup_to_secure_description)
            }
            primaryButton {
                text = resourceReference(R.string.hw_backup_need_action)
                onClick {
                    pushRoute(
                        HotWalletFeatureEntry.WalletBackup(
                            userWalletId = params.userWalletId,
                            isColdWalletOptionShown = false,
                        ),
                    )
                    closeBs()
                }
            }
        }
        messageSender.send(message)
    }

    private fun unlockWalletIfNeedAndProceed(action: (authorizationRequired: Boolean) -> Unit) {
        val userWallet = getUserWalletUseCase(params.userWalletId)
            .getOrElse { error("User wallet with id ${params.userWalletId} not found") }
        if (userWallet is UserWallet.Hot) {
            val hotWalletId = userWallet.hotWalletId
            when (hotWalletId.authType) {
                HotWalletId.AuthType.NoPassword -> {
                    action(false)
                }
                HotWalletId.AuthType.Password,
                HotWalletId.AuthType.Biometry,
                -> modelScope.launch {
                    unlockHotWalletContextualUseCase.invoke(hotWalletId)
                        .onLeft {
                            TangemLogger.e("Unable to unlock wallet with id ${params.userWalletId}", it)
                        }
                        .onRight {
                            action(true)
                        }
                }
            }
        }
    }

    private fun onAddAccountClick(isAddCryptoAccountEnabled: Boolean, isAddJointAccountEnabled: Boolean) {
        if (forgetWalletJobHolder.isActive) return

        if (isJointAccountEnabled) {
            bottomSheetNavigation.activate(
                WalletSettingsBSConfig.AddAccountType(
                    isCryptoAccountEnabled = isAddCryptoAccountEnabled,
                    isJointAccountEnabled = isAddJointAccountEnabled,
                ),
            )
        } else {
            openCreateCryptoAccount()
        }
    }

    fun onAddCryptoAccountClick(isEnabled: Boolean) {
        bottomSheetNavigation.dismiss()
        if (isEnabled) {
            openCreateCryptoAccount()
        } else {
            accountItemsDelegate.canNotAddAccountDialog()
        }
    }

    fun onAddJointAccountClick(isEnabled: Boolean) {
        val source = JointAccountFeatureEntry.JointAccountCreation.Source.AddAccount
        analyticsEventHandler.send(JointAccountAnalyticsEvent.ButtonCreateJointAccount(source = source))
        bottomSheetNavigation.dismiss()
        if (isEnabled) {
            pushRoute(
                JointAccountFeatureEntry.JointAccountCreation(userWalletId = params.userWalletId, source = source),
            )
        } else {
            analyticsEventHandler.send(JointAccountAnalyticsEvent.NoticeAccountsLimitReached(LimitSource.Create))
            accountItemsDelegate.canNotAddAccountDialog()
        }
    }

    private fun openCreateCryptoAccount() {
        pushRoute(AccountFeatureEntry.CreateAccount(params.userWalletId))
    }

    private fun onAccountReorder(fromIndex: Int, toIndex: Int) {
        state.update { prevState ->
            prevState.copy(
                items = prevState.items.mutate {
                    it.add(toIndex, it.removeAt(fromIndex))
                },
            )
        }
    }

    private fun List<WalletSettingsAccountsUM>.hasReorderableAccounts(): Boolean {
        val reorderableCount = count { item ->
            item is WalletSettingsAccountsUM.Account ||
                item is WalletSettingsAccountsUM.JointAccount ||
                item is WalletSettingsAccountsUM.CollectiblesAccount
        }

        return reorderableCount > 1
    }

    private fun onAccountDragStopped() {
        val accountIds = state.value.items.mapNotNull { itemUM ->
            when (itemUM) {
                is WalletSettingsAccountsUM.Account ->
                    AccountId.forCryptoPortfolio(userWalletId = params.userWalletId, value = itemUM.state.id)
                        .getOrNull()
                is WalletSettingsAccountsUM.JointAccount ->
                    AccountId.forJointAccount(userWalletId = params.userWalletId, value = itemUM.state.id)
                        .getOrNull()
                is WalletSettingsAccountsUM.CollectiblesAccount ->
                    AccountId.forCollectiblesAccount(userWalletId = params.userWalletId)
                else -> null
            }
        }

        accountListSortingSaver.save(accountIds = accountIds)
    }

    private fun onForgetWalletClick(userWallet: UserWallet) {
        when (userWallet) {
            is UserWallet.Cold -> messageSender.send(buildColdForgetDialog())
            is UserWallet.Hot -> modelScope.launch { sendHotForgetSheet(userWallet) }
        }
    }

    private fun buildColdForgetDialog() = DialogMessage(
        message = resourceReference(
            id = R.string.user_wallet_list_delete_prompt,
        ),
        firstActionBuilder = {
            EventMessageAction(
                title = resourceReference(R.string.common_forget),
                isWarning = true,
                onClick = ::forgetWallet,
            )
        },
        secondActionBuilder = { cancelAction() },
    )

    private suspend fun sendHotForgetSheet(userWallet: UserWallet.Hot) {
        val hasCloudBackup = hotWalletFeatureToggles.isGoogleDriveBackupEnabled &&
            getCloudBackupStateUseCase(userWallet.walletId.stringValue)

        analyticsEventHandler.send(
            event = WalletSettingsAnalyticEvents.ForgetWalletRequest(
                source = AnalyticsParam.ScreensSources.WalletSettings.value,
                cloudBackupState = resolveCloudBackupState(userWallet),
                isBackedUp = userWallet.isBackedUp,
            ),
        )

        if (hasCloudBackup) {
            sendForgetWithCloudBackupSheet(userWallet)
        } else {
            sendForgetSeedBackupSheet(userWallet)
        }
    }

    private fun socialBackupState(): Boolean? = false.takeIf { socialLoginFeatureToggles.isSocialLoginEnabled }

    private fun manualBackupState(isBackedUp: Boolean): Boolean? =
        isBackedUp.takeIf { hotWalletFeatureToggles.isGoogleDriveBackupEnabled }

    private suspend fun resolveCloudBackupState(userWallet: UserWallet.Hot): AnalyticsParam.CloudBackupState? {
        if (!hotWalletFeatureToggles.isGoogleDriveBackupEnabled) return null

        return getCloudBackupStatusUseCase(userWallet.walletId.stringValue).toAnalyticsState()
    }

    private fun sendForgetWithCloudBackupSheet(userWallet: UserWallet.Hot) {
        messageSender.send(
            bottomSheetMessage {
                infoBlock {
                    icon(R.drawable.ic_alert_triangle_20) {
                        type = MessageBottomSheetUM.Icon.Type.Attention
                        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                    }
                    title = resourceReference(R.string.hw_remove_wallet_cloud_backup_title)
                    body = resourceReference(
                        id = R.string.hw_remove_wallet_cloud_backup_description,
                        formatArgs = wrappedList(resourceReference(R.string.hw_cloud_backup_service_name)),
                    )
                }
                secondaryButton {
                    text = resourceReference(R.string.hw_remove_wallet_forget_and_delete_backup)
                    onClick {
                        pushRoute(
                            HotWalletFeatureEntry.ForgetWallet(userWallet.walletId, shouldDeleteCloudBackup = true),
                        )
                        closeBs()
                    }
                }
                primaryButton {
                    text = resourceReference(R.string.hw_remove_wallet_action_forget_title)
                    onClick {
                        pushRoute(
                            HotWalletFeatureEntry.ForgetWallet(userWallet.walletId, shouldDeleteCloudBackup = false),
                        )
                        closeBs()
                    }
                }
            },
        )
    }

    @Suppress("LongMethod")
    private fun sendForgetSeedBackupSheet(userWallet: UserWallet.Hot) {
        // Any backup, not the seed phrase alone: a wallet kept by social recovery survives being
        // forgotten, so it must not be offered the "forget anyway" wording.
        val isBackedUp = state.value.isWalletBackedUp

        if (!isBackedUp) {
            analyticsEventHandler.send(
                event = WalletSettingsAnalyticEvents.NoticeBackupFirst(
                    source = AnalyticsParam.ScreensSources.WalletSettings.value,
                    action = WalletSettingsAnalyticEvents.NoticeBackupFirst.Action.Remove,
                    cloudBackupState = AnalyticsParam.CloudBackupState.Incomplete
                        .takeIf { hotWalletFeatureToggles.isGoogleDriveBackupEnabled },
                    isBackedUp = manualBackupState(isBackedUp = false),
                    isSocialBackedUp = socialBackupState(),
                ),
            )
        }

        messageSender.send(
            bottomSheetMessage {
                infoBlock {
                    icon(R.drawable.ic_alert_triangle_20) {
                        type = MessageBottomSheetUM.Icon.Type.Attention
                        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                    }
                    title = resourceReference(R.string.hw_remove_wallet_notification_title_v2)
                    body = if (isBackedUp) {
                        resourceReference(R.string.hw_remove_wallet_notification_description_has_backup_v2)
                    } else {
                        resourceReference(R.string.hw_remove_wallet_notification_description_without_backup)
                    }
                }
                if (isBackedUp) {
                    secondaryButton {
                        text = resourceReference(R.string.hw_remove_wallet_notification_action_forget)
                        onClick {
                            pushRoute(HotWalletFeatureEntry.ForgetWallet(userWallet.walletId))
                            closeBs()
                        }
                    }
                } else {
                    secondaryButton {
                        text = resourceReference(R.string.hw_remove_wallet_notification_action_forget_anyway)
                        onClick {
                            pushRoute(HotWalletFeatureEntry.ForgetWallet(userWallet.walletId))
                            closeBs()
                        }
                    }
                }
                // The seed phrase itself only when it was saved: a social-only wallet has no phrase the user
                // has seen, so it goes to the backup options instead.
                if (userWallet.isBackedUp) {
                    primaryButton {
                        text = resourceReference(R.string.hw_remove_wallet_notification_action_backup_view_v2)
                        onClick {
                            unlockWalletIfNeedAndProceed {
                                pushRoute(HotWalletFeatureEntry.ViewPhrase(userWallet.walletId))
                            }
                            closeBs()
                        }
                    }
                } else {
                    primaryButton {
                        text = resourceReference(R.string.hw_remove_wallet_notification_action_backup_go)
                        onClick {
                            pushRoute(
                                HotWalletFeatureEntry.WalletBackup(
                                    userWalletId = userWallet.walletId,
                                    isColdWalletOptionShown = false,
                                ),
                            )
                            closeBs()
                        }
                    }
                }
            },
        )
    }

    private fun onLogOutClick() {
        analyticsEventHandler.send(WalletSettingsAnalyticEvents.LogOutRequest())
        messageSender.send(
            DialogMessage(
                title = resourceReference(R.string.social_wallet_log_out_title),
                message = resourceReference(
                    R.string.social_wallet_log_out_description_v2,
                    wrappedList(SocialLoginProvider.Google.displayName),
                ),
                firstActionBuilder = {
                    EventMessageAction(
                        title = resourceReference(R.string.social_wallet_settings_log_out),
                        isWarning = true,
                        onClick = {
                            forgetWallet(
                                onForgotten = {
                                    analyticsEventHandler.send(WalletSettingsAnalyticEvents.WalletLoggedOut())
                                },
                            )
                        },
                    )
                },
                secondActionBuilder = { cancelAction() },
            ),
        )
    }

    private fun onDeleteWalletClick(userWallet: UserWallet.Hot) {
        analyticsEventHandler.send(WalletSettingsAnalyticEvents.DeleteWalletRequest())
        messageSender.send(
            bottomSheetMessage {
                infoBlock {
                    icon(R.drawable.ic_alert_triangle_20) {
                        type = MessageBottomSheetUM.Icon.Type.Attention
                        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                    }
                    title = resourceReference(R.string.social_wallet_delete_title)
                    body = resourceReference(
                        R.string.social_wallet_delete_description,
                        wrappedList(SocialLoginProvider.Google.displayName),
                    )
                }
                secondaryButton {
                    text = resourceReference(R.string.social_wallet_delete_anyway)
                    onClick {
                        pushRoute(
                            HotWalletFeatureEntry.ForgetWallet(userWallet.walletId, shouldDeleteSocialRecovery = true),
                        )
                        closeBs()
                    }
                }
                if (userWallet.isBackedUp) {
                    primaryButton {
                        text = resourceReference(R.string.hw_remove_wallet_notification_action_backup_view_v2)
                        onClick {
                            unlockWalletIfNeedAndProceed {
                                pushRoute(HotWalletFeatureEntry.ViewPhrase(userWallet.walletId))
                            }
                            closeBs()
                        }
                    }
                } else {
                    primaryButton {
                        text = resourceReference(R.string.hw_remove_wallet_notification_action_backup_go)
                        onClick {
                            pushRoute(
                                HotWalletFeatureEntry.WalletBackup(
                                    userWalletId = userWallet.walletId,
                                    isColdWalletOptionShown = false,
                                ),
                            )
                            closeBs()
                        }
                    }
                }
            },
        )
    }
}