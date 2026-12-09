package com.tangem.feature.wallet.presentation.wallet.domain

import com.tangem.common.ui.userwallet.ext.walletInterationIcon
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.producer.SingleAccountStatusListProducer
import com.tangem.domain.appupdate.model.AppUpdateState
import com.tangem.domain.appupdate.usecase.GetAppUpdateStateUseCase
import com.tangem.domain.assetsdiscovery.model.AssetsDiscoveryProgress
import com.tangem.domain.assetsdiscovery.usecase.ObserveAssetsDiscoveryUseCase
import com.tangem.domain.card.CardTypesResolver
import com.tangem.domain.card.IsWalletBackupProblematicUseCase
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.collectibles.usecase.GetMissingCollectiblesOwnerKeysCountUseCase
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.hotwallet.CheckHotWalletUpgradeBannerUseCase
import com.tangem.domain.hotwallet.GetAccessCodeSkippedUseCase
import com.tangem.domain.hotwallet.GetUpgradeBannerClosureTimestampUseCase
import com.tangem.domain.hotwallet.ShouldShowUpgradeHotWalletBannerUseCase
import com.tangem.domain.jointaccount.usecase.GetMissingJointOwnerKeysCountUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isColdWallet
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.sociallogin.usecase.IsSocialBackupCompletedUseCase
import com.tangem.domain.wallets.hot.RestoredWalletSyncStatus
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.GetWalletLinkStatusUseCase
import com.tangem.domain.wallets.usecase.IsNeedToBackupUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.feature.wallet.child.wallet.model.intents.WalletClickIntents
import com.tangem.feature.wallet.impl.R
import com.tangem.feature.wallet.presentation.account.AccountDependencies
import com.tangem.feature.wallet.presentation.wallet.state.WalletLinkProgressHolder
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletNotificationUM
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.coroutines.combine8
import com.tangem.utils.extensions.addIf
import com.tangem.utils.extensions.isPositive
import com.tangem.utils.extensions.orZero
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import javax.inject.Inject

/**
 * Factory for creating a list of notifications that can be shown on the wallet screen.
 * These notifications are critical and should be shown separately from each other.
 */
@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class GetWalletNotificationsFactory @Inject constructor(
    private val isDemoCardUseCase: IsDemoCardUseCase,
    private val isNeedToBackupUseCase: IsNeedToBackupUseCase,
    private val isWalletBackupProblematicUseCase: IsWalletBackupProblematicUseCase,
    private val accountDependencies: AccountDependencies,
    private val getAccessCodeSkippedUseCase: GetAccessCodeSkippedUseCase,
    private val hasSingleWalletSignedHashesUseCase: HasSingleWalletSignedHashesUseCase,
    private val observeAssetsDiscoveryUseCase: ObserveAssetsDiscoveryUseCase,
    private val getAppUpdateStateUseCase: GetAppUpdateStateUseCase,
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val getMissingJointOwnerKeysCountUseCase: GetMissingJointOwnerKeysCountUseCase,
    private val getMissingCollectiblesOwnerKeysCountUseCase: GetMissingCollectiblesOwnerKeysCountUseCase,
    private val onboardingRepository: OnboardingRepository,
    private val shouldShowUpgradeHotWalletBannerUseCase: ShouldShowUpgradeHotWalletBannerUseCase,
    private val getUpgradeBannerClosureTimestampUseCase: GetUpgradeBannerClosureTimestampUseCase,
    private val checkHotWalletUpgradeBannerUseCase: CheckHotWalletUpgradeBannerUseCase,
    private val isSocialBackupCompletedUseCase: IsSocialBackupCompletedUseCase,
    private val getWalletLinkStatusUseCase: GetWalletLinkStatusUseCase,
    private val walletLinkProgressHolder: WalletLinkProgressHolder,
    private val restoredWalletSyncStatus: RestoredWalletSyncStatus,
) {
    private fun assetsDiscoveryProgressFlow(userWallet: UserWallet): Flow<AssetsDiscoveryProgress> =
        if (userWallet is UserWallet.Hot) {
            observeAssetsDiscoveryUseCase(userWallet.walletId).distinctUntilChanged()
        } else {
            flowOf(AssetsDiscoveryProgress.Idle)
        }

    /**
     * The [snapshot] handed to [create] is taken when the screen subscribes and goes stale while the screen
     * stays alive: finishing activation (setting an access code, backing the wallet up) mutates the stored
     * wallet without recreating the subscriber. Only the finalize-activation gate reads the re-fetched
     * wallet — it is the one that depends on [UserWallet.Hot.hotWalletId] and [UserWallet.Hot.backedUp],
     * both of which the activation flow changes in place.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun freshWalletWithBackupFlow(snapshot: UserWallet): Flow<Pair<UserWallet, Boolean>> {
        return getUserWalletUseCase.invokeFlow(snapshot.walletId)
            .map { it.getOrNull() ?: snapshot }
            .distinctUntilChanged()
            .flatMapLatest { wallet -> isWalletBackedUpUseCase.flow(wallet).map { wallet to it } }
            .distinctUntilChanged()
    }

    /**
     * A social login wallet has to get an actual access code to finish its setup: skipping the code is
     * honoured only for wallets without social recovery.
     */
    private fun isAccessCodeSkipHonouredFlow(userWallet: UserWallet): Flow<Boolean> = combine(
        getAccessCodeSkippedUseCase(userWallet.walletId),
        isSocialBackupCompletedUseCase.flow(userWallet.walletId),
    ) { isSkipped, hasSocialBackup -> isSkipped && !hasSocialBackup }
        .distinctUntilChanged()

    private fun accountStateFlow(userWallet: UserWallet): Flow<AccountState> {
        val params = SingleAccountStatusListProducer.Params(userWallet.walletId)

        return combine(
            flow = accountDependencies.singleAccountStatusListSupplier(params),
            flow2 = onboardingRepository.isMainOnboardingBannerHidden(userWallet.walletId).distinctUntilChanged(),
            flow3 = restoredWalletSyncStatus.isSyncing(userWallet.walletId),
            transform = ::Triple,
        )
            .runningFold(initial = null, operation = ::reduceAccountState)
            .filterNotNull()
    }

    private fun reduceAccountState(
        previous: AccountState?,
        update: Triple<AccountStatusList, Boolean, Boolean>,
    ): AccountState {
        val (accountList, isTangemPayPromoHidden, isRestoreSyncing) = update

        return AccountState(
            accountList = accountList,
            isOutdatedDataShown = nextOutdatedDataShown(
                totalFiatBalance = accountList.totalFiatBalance,
                wasShown = previous?.isOutdatedDataShown == true,
            ),
            isTangemPayPromoHidden = isTangemPayPromoHidden,
            isRestoreSyncing = isRestoreSyncing,
        )
    }

    /** The stored upgrade banner flag and the last closure time; a Cold wallet never gets the banner. */
    private fun upgradeBannerPrefsFlow(userWallet: UserWallet): Flow<Pair<Boolean, Long?>> =
        if (userWallet is UserWallet.Hot) {
            combine(
                shouldShowUpgradeHotWalletBannerUseCase(userWallet.walletId),
                getUpgradeBannerClosureTimestampUseCase(userWallet.walletId),
                ::Pair,
            ).distinctUntilChanged()
        } else {
            flowOf(false to null)
        }

    /** A link status that can't be read is treated as linked, so it never blocks the notifications or nags the user */
    private fun isWalletLinkedFlow(userWallet: UserWallet): Flow<Boolean> =
        getWalletLinkStatusUseCase(userWallet).onEmpty { emit(true) }

    /** Whether the wallet is linked, and whether it is being linked right now */
    private fun linkStateFlow(userWallet: UserWallet): Flow<Pair<Boolean, Boolean>> = combine(
        isWalletLinkedFlow(userWallet),
        walletLinkProgressHolder.isLinking(userWallet.walletId),
        ::Pair,
    )

    @Suppress("LongMethod")
    fun create(userWallet: UserWallet, clickIntents: WalletClickIntents): Flow<WalletNotificationsSnapshot> {
        val cardTypesResolver = (userWallet as? UserWallet.Cold)?.scanResponse?.cardTypesResolver

        return combine8(
            flow1 = accountStateFlow(userWallet),
            flow2 = isNeedToBackupUseCase(userWallet.walletId).distinctUntilChanged(),
            flow3 = isAccessCodeSkipHonouredFlow(userWallet),
            flow4 = assetsDiscoveryProgressFlow(userWallet),
            flow5 = getAppUpdateStateUseCase.getBannerStateFlow(),
            flow6 = freshWalletWithBackupFlow(userWallet),
            flow7 = upgradeBannerPrefsFlow(userWallet),
            flow8 = linkStateFlow(userWallet),
        ) {
                accountState,
                isNeedToBackup,
                shouldAccessCodeSkipped,
                discoveryProgress,
                appUpdateState,
                activationState,
                upgradeBannerPrefs,
                linkState,
            ->
            val (accountList, isOutdatedDataShown, isTangemPayPromoHidden) = accountState
            val (activationWallet, isWalletBackedUp) = activationState
            val (shouldShowUpgradeBanner, upgradeBannerClosureTimestamp) = upgradeBannerPrefs
            val (isWalletLinked, isWalletLinking) = linkState

            val totalFiatBalance = accountList.totalFiatBalance
            val flattenCurrencies = accountList.flattenCurrencies()
            val jointAccounts = accountList.accountStatuses.mapNotNull { it.account as? Account.Joint }
            val collectiblesAccounts = accountList.accountStatuses.mapNotNull { it.account as? Account.Collectibles }

            val paymentAccountStatus = accountList.accountStatuses
                .filterIsInstance<AccountStatus.Payment>()
                .firstOrNull()

            val isAddFundsBannerShown = isAddFundsBannerVisible(totalFiatBalance)

            val notifications = buildList {
                addUsedOutdatedDataNotification(isOutdatedDataShown = isOutdatedDataShown)

                addAddFundsBanner(
                    isVisible = isAddFundsBannerShown,
                    userWallet = userWallet,
                    clickIntents = clickIntents,
                )

                addCriticalNotifications(userWallet, clickIntents)

                addLinkWalletNotification(
                    userWallet = activationWallet,
                    isWalletLinked = isWalletLinked,
                    isWalletLinking = isWalletLinking,
                    clickIntents = clickIntents,
                )

                if (!isAddFundsBannerShown) {
                    addFinishWalletActivationNotification(
                        userWallet = activationWallet,
                        isBackupExists = isWalletBackedUp,
                        totalFiatBalance = totalFiatBalance,
                        clickIntents = clickIntents,
                        shouldAccessCodeSkipped = shouldAccessCodeSkipped,
                    )

                    addUpgradeHotWalletPromoNotification(
                        userWallet = userWallet,
                        totalFiatBalance = totalFiatBalance,
                        flattenCurrencies = flattenCurrencies,
                        shouldShowUpgradeBanner = shouldShowUpgradeBanner,
                        closureTimestamp = upgradeBannerClosureTimestamp,
                        clickIntents = clickIntents,
                    )
                }

                addInformationalNotifications(
                    userWallet = userWallet,
                    derivedKeysWallet = activationWallet,
                    cardTypesResolver = cardTypesResolver,
                    flattenCurrencies = flattenCurrencies,
                    jointAccounts = jointAccounts,
                    collectiblesAccounts = collectiblesAccounts,
                    isRestoreSyncing = accountState.isRestoreSyncing,
                    clickIntents = clickIntents,
                )

                addWarningNotifications(
                    userWallet = userWallet,
                    cardTypesResolver = cardTypesResolver,
                    flattenCurrencies = flattenCurrencies,
                    isNeedToBackup = isNeedToBackup,
                    clickIntents = clickIntents,
                )

                addAssetsDiscoveryCompletedNotification(
                    userWallet = userWallet,
                    assetsDiscoveryProgress = discoveryProgress,
                    clickIntents = clickIntents,
                )

                if (paymentAccountStatus != null) {
                    addTangemPayWarnings(
                        status = paymentAccountStatus,
                        isPromoHidden = isTangemPayPromoHidden,
                        userWallet = userWallet,
                        walletClickIntents = clickIntents,
                    )
                }

                addSoftUpdateBanner(appUpdateState, clickIntents)
            }.sortedBy { it.type.ordinal }.toImmutableList()

            WalletNotificationsSnapshot(
                notifications = notifications,
                balanceState = getBalanceState(totalFiatBalance, flattenCurrencies),
            )
        }
    }

    /** Every network fetch marks the statuses as cache first, so a status still on cache is being refreshed */
    private fun getBalanceState(
        totalFiatBalance: TotalFiatBalance,
        currencies: List<CryptoCurrencyStatus>,
    ): NotificationsBalanceState {
        val isRefreshing = currencies.any { it.value.sources.networkSource == StatusSource.CACHE }

        return when {
            totalFiatBalance is TotalFiatBalance.Loading -> NotificationsBalanceState.Loading
            isRefreshing -> NotificationsBalanceState.Resolved
            else -> NotificationsBalanceState.Settled
        }
    }

    private fun MutableList<WalletNotificationUM>.addSoftUpdateBanner(
        appUpdateState: AppUpdateState,
        clickIntents: WalletClickIntents,
    ) {
        addIf(
            element = WalletNotificationUM.SoftUpdateAvailable(onUpdateClick = clickIntents::onSoftUpdateClick),
            condition = appUpdateState == AppUpdateState.OptionalUpdate,
        )
    }

    /** A refresh resets the source from cache-only to cache, so the banner is kept until the data is actual */
    private fun nextOutdatedDataShown(totalFiatBalance: TotalFiatBalance, wasShown: Boolean): Boolean {
        val source = (totalFiatBalance as? TotalFiatBalance.Loaded)?.source

        return when (source) {
            StatusSource.ONLY_CACHE -> true
            StatusSource.CACHE -> wasShown
            StatusSource.ACTUAL, null -> false
        }
    }

    private fun MutableList<WalletNotificationUM>.addUsedOutdatedDataNotification(isOutdatedDataShown: Boolean) {
        addIf(element = WalletNotificationUM.UsedOutdatedData, condition = isOutdatedDataShown)
    }

    private fun isAddFundsBannerVisible(totalFiatBalance: TotalFiatBalance): Boolean {
        val loaded = totalFiatBalance as? TotalFiatBalance.Loaded ?: return false
        return loaded.amount.orZero().signum() == 0
    }

    private fun MutableList<WalletNotificationUM>.addAddFundsBanner(
        isVisible: Boolean,
        userWallet: UserWallet,
        clickIntents: WalletClickIntents,
    ) {
        addIf(
            element = WalletNotificationUM.AddFunds(
                onClick = { clickIntents.onAddFundsPromoClick(userWallet.walletId) },
            ),
            condition = isVisible,
        )
    }

    private fun MutableList<WalletNotificationUM>.addCriticalNotifications(
        userWallet: UserWallet,
        clickIntents: WalletClickIntents,
    ) {
        if (userWallet !is UserWallet.Cold) {
            return
        }

        val cardTypesResolver = userWallet.scanResponse.cardTypesResolver
        addIf(
            element = WalletNotificationUM.BackupError { clickIntents.onBackupErrorClick() },
            condition = isWalletBackupProblematicUseCase(userWallet),
        )

        addIf(
            element = WalletNotificationUM.DevCard,
            condition = !cardTypesResolver.isReleaseFirmwareType(),
        )

        addIf(
            element = WalletNotificationUM.FailedCardValidation,
            condition = cardTypesResolver.isReleaseFirmwareType() && cardTypesResolver.isAttestationFailed(),
        )

        cardTypesResolver.getRemainingSignatures()?.let { remainingSignatures ->
            addIf(
                element = WalletNotificationUM.LowSignatures(count = remainingSignatures),
                condition = remainingSignatures <= MAX_REMAINING_SIGNATURES_COUNT,
            )
        }
    }

    private fun MutableList<WalletNotificationUM>.addLinkWalletNotification(
        userWallet: UserWallet,
        isWalletLinked: Boolean,
        isWalletLinking: Boolean,
        clickIntents: WalletClickIntents,
    ) {
        addIf(isWalletLinked.not()) {
            WalletNotificationUM.LinkWalletToDevice(
                tangemIcon = walletInterationIcon(userWallet),
                isHotWallet = userWallet is UserWallet.Hot,
                shouldShowProgress = isWalletLinking,
                onLinkClick = { clickIntents.onLinkWalletClick(userWallet) },
            )
        }
    }

    private suspend fun MutableList<WalletNotificationUM>.addInformationalNotifications(
        userWallet: UserWallet,
        derivedKeysWallet: UserWallet,
        cardTypesResolver: CardTypesResolver?,
        flattenCurrencies: List<CryptoCurrencyStatus>,
        jointAccounts: List<Account.Joint>,
        collectiblesAccounts: List<Account.Collectibles>,
        isRestoreSyncing: Boolean,
        clickIntents: WalletClickIntents,
    ) {
        addIf(
            element = WalletNotificationUM.DemoCard,
            condition = cardTypesResolver != null && isDemoCardUseCase(cardId = cardTypesResolver.getCardId()),
        )

        if (!isRestoreSyncing) {
            addMissingAddressesNotification(
                userWallet = userWallet,
                derivedKeysWallet = derivedKeysWallet,
                flattenCurrencies = flattenCurrencies,
                jointAccounts = jointAccounts,
                collectiblesAccounts = collectiblesAccounts,
                clickIntents = clickIntents,
            )
        }
    }

    private suspend fun MutableList<WalletNotificationUM>.addMissingAddressesNotification(
        userWallet: UserWallet,
        derivedKeysWallet: UserWallet,
        flattenCurrencies: List<CryptoCurrencyStatus>,
        jointAccounts: List<Account.Joint>,
        collectiblesAccounts: List<Account.Collectibles>,
        clickIntents: WalletClickIntents,
    ) {
        val currencies = flattenCurrencies.getMissingAddressCurrencies()
        val missingJointOwnerKeysCount = getMissingJointOwnerKeysCountUseCase(jointAccounts, derivedKeysWallet)
        val missingCollectiblesOwnerKeysCount = getMissingCollectiblesOwnerKeysCountUseCase(
            collectiblesAccounts,
            derivedKeysWallet,
        )
        val missingAddressesCount = currencies.distinctBy { it.network.id }.count() +
            missingJointOwnerKeysCount +
            missingCollectiblesOwnerKeysCount

        addIf(
            element = WalletNotificationUM.MissingAddresses(
                tangemIcon = walletInterationIcon(userWallet),
                missingAddressesCount = missingAddressesCount,
                isHotWallet = userWallet is UserWallet.Hot,
                onGenerateClick = {
                    clickIntents.onGenerateMissedAddressesClick(
                        userWalletId = userWallet.walletId,
                        missedAddressCurrencies = currencies,
                        isCollectiblesOwnerKeyMissing = missingCollectiblesOwnerKeysCount > 0,
                    )
                },
            ),
            condition = missingAddressesCount > 0,
        )
    }

    private fun List<CryptoCurrencyStatus>.getMissingAddressCurrencies(): List<CryptoCurrency> {
        return this
            .filter { it.value is CryptoCurrencyStatus.MissedDerivation }
            .map(CryptoCurrencyStatus::currency)
    }

    private suspend fun MutableList<WalletNotificationUM>.addWarningNotifications(
        userWallet: UserWallet,
        cardTypesResolver: CardTypesResolver?,
        flattenCurrencies: List<CryptoCurrencyStatus>,
        isNeedToBackup: Boolean,
        clickIntents: WalletClickIntents,
    ) {
        addIf(
            element = WalletNotificationUM.MissingBackup(
                onClick = clickIntents::onAddBackupCardClick,
            ),
            condition = isNeedToBackup,
        )

        addIf(
            element = WalletNotificationUM.TestnetCard,
            condition = cardTypesResolver?.isTestCard() == true,
        )

        addIf(
            element = WalletNotificationUM.SomeNetworksUnreachable,
            condition = flattenCurrencies.hasUnreachableNetworks(),
        )

        addCloreMigrationNotification(userWallet, flattenCurrencies, clickIntents)

        addIf(
            element = WalletNotificationUM.NumberOfSignedHashesIncorrect(
                onCloseClick = clickIntents::onCloseAlreadySignedHashesWarningClick,
            ),
            condition = hasSignedHashes(userWallet, flattenCurrencies.firstOrNull()),
        )
    }

    private fun MutableList<WalletNotificationUM>.addTangemPayWarnings(
        status: AccountStatus.Payment,
        isPromoHidden: Boolean,
        userWallet: UserWallet,
        walletClickIntents: WalletClickIntents,
    ) {
        val notification = when (status.value) {
            is PaymentAccountStatusValue.Error.NotSynced -> WalletNotificationUM.TangemPayRefreshNeeded(
                buttonText = resourceReference(id = R.string.tangempay_sync_needed_button),
                onRefreshClick = { walletClickIntents.onRefreshPayToken(userWallet) },
                shouldShowProgress = false,
                isColdWallet = userWallet.isColdWallet,
            )
            is PaymentAccountStatusValue.NotCreated -> if (isPromoHidden) {
                null
            } else {
                WalletNotificationUM.TangemPayPromo(
                    onLaterClick = { walletClickIntents.onOnboardingBannerCloseClick(userWallet.walletId) },
                    onLearnMoreClick = { walletClickIntents.onOnboardingBannerClick(userWallet.walletId) },
                )
            }
            is PaymentAccountStatusValue.Error.Unavailable -> WalletNotificationUM.TangemPayUnreachable
            is PaymentAccountStatusValue.Error.CardIssueFailed,
            is PaymentAccountStatusValue.Error.ExposedDevice,
            is PaymentAccountStatusValue.Verified,
            is PaymentAccountStatusValue.Loaded,
            is PaymentAccountStatusValue.Loading,
            is PaymentAccountStatusValue.KycRequired,
            is PaymentAccountStatusValue.UnderReview,
            is PaymentAccountStatusValue.Empty,
            is PaymentAccountStatusValue.Deactivated,
            -> null
        }
        notification?.let(::add)
    }

    private fun MutableList<WalletNotificationUM>.addCloreMigrationNotification(
        userWallet: UserWallet,
        flattenCurrencies: List<CryptoCurrencyStatus>,
        clickIntents: WalletClickIntents,
    ) {
        val cloreCurrency = flattenCurrencies.findCloreCurrency() ?: return

        addIf(
            condition = userWallet.isMultiCurrency,
            element = WalletNotificationUM.CloreMigration(
                onStartMigrationClick = { clickIntents.onCloreMigrationClick(cloreCurrency) },
            ),
        )
    }

    private fun List<CryptoCurrencyStatus>.findCloreCurrency(): CryptoCurrencyStatus? {
        return find { currencyStatus ->
            BlockchainUtils.isClore(currencyStatus.currency.network.rawId)
        }
    }

    private fun List<CryptoCurrencyStatus>.hasUnreachableNetworks(): Boolean {
        return any { it.value is CryptoCurrencyStatus.Unreachable }
    }

    private fun MutableList<WalletNotificationUM>.addAssetsDiscoveryCompletedNotification(
        userWallet: UserWallet,
        assetsDiscoveryProgress: AssetsDiscoveryProgress,
        clickIntents: WalletClickIntents,
    ) {
        addIf(
            element = WalletNotificationUM.AssetsDiscoveryCompleted(
                onCloseClick = { clickIntents.onDismissAssetsDiscoveryNotification(userWallet.walletId) },
                onManageTokensClick = { clickIntents.onAssetsDiscoveryManageClick(userWallet.walletId) },
            ),
            condition = assetsDiscoveryProgress is AssetsDiscoveryProgress.Completed,
        )
    }

    private fun MutableList<WalletNotificationUM>.addFinishWalletActivationNotification(
        userWallet: UserWallet,
        isBackupExists: Boolean,
        totalFiatBalance: TotalFiatBalance,
        clickIntents: WalletClickIntents,
        shouldAccessCodeSkipped: Boolean,
    ) {
        if (userWallet !is UserWallet.Hot) return

        if (totalFiatBalance is TotalFiatBalance.Loading) return

        val isAccessCodeRequired = userWallet.hotWalletId.authType == HotWalletId.AuthType.NoPassword &&
            !shouldAccessCodeSkipped
        val shouldShowFinishActivation = !isBackupExists || isAccessCodeRequired

        val isCritical = totalFiatBalance is TotalFiatBalance.Loaded && totalFiatBalance.amount.orZero().isPositive()

        addIf(
            element = WalletNotificationUM.FinishWalletActivation(
                isCritical = isCritical,
                onClick = { clickIntents.onFinishWalletActivationClick(isBackupExists) },
                isBackupExists = isBackupExists,
            ),
            condition = shouldShowFinishActivation,
        )
    }

    @Suppress("LongParameterList")
    private suspend fun MutableList<WalletNotificationUM>.addUpgradeHotWalletPromoNotification(
        userWallet: UserWallet,
        totalFiatBalance: TotalFiatBalance,
        flattenCurrencies: List<CryptoCurrencyStatus>,
        shouldShowUpgradeBanner: Boolean,
        closureTimestamp: Long?,
        clickIntents: WalletClickIntents,
    ) {
        if (userWallet !is UserWallet.Hot) return

        // Until the balance is known, the Add funds banner may still replace this one.
        if (totalFiatBalance is TotalFiatBalance.Loading) return

        val shouldShow = checkHotWalletUpgradeBannerUseCase(
            walletId = userWallet.walletId,
            hasBalance = flattenCurrencies.any { it.value.amount.orZero().isPositive() },
            shouldShowUpgradeBanner = shouldShowUpgradeBanner,
            closureTimestamp = closureTimestamp,
        ).getOrNull() == true

        addIf(shouldShow) {
            WalletNotificationUM.UpgradeHotWalletPromo(
                onLaterClick = { clickIntents.onCloseUpgradeBannerClick(userWallet.walletId) },
                onUpgradeClick = { clickIntents.onUpgradeHotWalletClick(userWallet.walletId) },
            )
        }
    }

    private suspend fun hasSignedHashes(
        selectedWallet: UserWallet,
        cryptoCurrencyStatus: CryptoCurrencyStatus?,
    ): Boolean {
        if (selectedWallet !is UserWallet.Cold || !selectedWallet.isMultiCurrency) return false
        val network = cryptoCurrencyStatus?.currency?.network ?: return false

        return hasSingleWalletSignedHashesUseCase(userWallet = selectedWallet, network = network)
            .conflate()
            .distinctUntilChanged()
            .firstOrNull() == true
    }

    private data class AccountState(
        val accountList: AccountStatusList,
        val isOutdatedDataShown: Boolean,
        val isTangemPayPromoHidden: Boolean,
        val isRestoreSyncing: Boolean,
    )

    private companion object {
        const val MAX_REMAINING_SIGNATURES_COUNT = 10
    }
}