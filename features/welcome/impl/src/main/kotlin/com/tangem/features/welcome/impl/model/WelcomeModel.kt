package com.tangem.features.welcome.impl.model

import com.tangem.common.core.TangemError
import com.tangem.common.ui.userwallet.state.UserWalletItemUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.AnalyticsSessionHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.domain.card.models.ScanConfig
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.hotWalletsCount
import com.tangem.domain.common.wallets.error.SaveWalletError
import com.tangem.domain.common.wallets.error.UnlockWalletError
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.*
import com.tangem.domain.settings.CanUseBiometryUseCase
import com.tangem.domain.wallets.builder.ColdUserWalletBuilder
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.GetCompletedBackupsUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.domain.wallets.usecase.NonBiometricUnlockWalletUseCase
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.features.introduction.AddWalletComponent
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.onboarding.v2.addresssync.AddressSyncAvailability
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.utils.UserWalletsFetcher
import com.tangem.features.welcome.impl.analytics.SignInAnalyticsEvent
import com.tangem.features.welcome.impl.ui.state.WelcomeUM
import com.tangem.features.welcome.unlock.UnlockWalletErrorHandler
import com.tangem.features.welcome.unlock.handle
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class WelcomeModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val uiMessageSender: UiMessageSender,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val nonBiometricUnlockWalletUseCase: NonBiometricUnlockWalletUseCase,
    private val canUseBiometryUseCase: CanUseBiometryUseCase,
    private val coldUserWalletBuilderFactory: ColdUserWalletBuilder.Factory,
    private val saveWalletUseCase: SaveWalletUseCase,
    private val walletsRepository: WalletsRepository,
    private val trackingContextProxy: TrackingContextProxy,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val analyticsSessionHandler: AnalyticsSessionHandler,
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase,
    private val getCompletedBackupsUseCase: GetCompletedBackupsUseCase,
    userWalletsFetcherFactory: UserWalletsFetcher.Factory,
    private val scanCardProcessor: ScanCardProcessor,
    private val messageSender: UiMessageSender,
    private val addressSyncAvailability: AddressSyncAvailability,
    private val unlockWalletErrorHandler: UnlockWalletErrorHandler,
) : Model() {

    val uiState: StateFlow<WelcomeUM>
        field = MutableStateFlow<WelcomeUM>(WelcomeUM.Plain)

    val addWalletSheetRequests: SharedFlow<Unit>
        field = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val addWalletModelCallbacks = AddWalletModelCallbacks()

    private val walletsFetcher = userWalletsFetcherFactory.create(
        messageSender = uiMessageSender,
        onlyMultiCurrency = false,
        isAuthMode = true,
        isClickableIfLocked = true,
        onWalletClick = ::onWalletClick,
    )
    private val walletsFetcherJobHolder = JobHolder()
    private val unlockWalletJobHolder = JobHolder()
    private val wallets = MutableStateFlow<ImmutableList<UserWalletItemUM>>(persistentListOf())
    private var hasLeftLockScreen = false
    private var isRoutedOut = false

    init {
        modelScope.launch {
            userWalletsListRepository.load()
            wallets.value = walletsFetcher.userWallets.first()

            analyticsEventHandler.send(SignInAnalyticsEvent.ScreenOpened(wallets.value.size))

            launch {
                walletsFetcher.userWallets
                    .collectLatest { userWallets ->
                        if (userWallets.isEmpty()) {
                            val reason = IntroductionFeatureEntry.EntryReason.LastWalletForgotten
                            leaveLockScreen(IntroductionFeatureEntry(entryReason = reason))
                        }

                        wallets.value = userWallets
                    }
            }

            tryToUnlockRightAway()
        }
    }

    private fun tryToUnlockRightAway() {
        modelScope.launch {
            if (canUnlockWithBiometrics()) {
                userWalletsListRepository.unlockAllWallets()
                    .onRight {
                        isRoutedOut = true
                        leaveLockScreen(WalletFeatureEntry)
                    }
                    .onLeft { error ->
                        error.handle(
                            specificWalletId = null,
                            isFromUnlockAll = true,
                            onUserCancelled = { tryToUnlockWithAccessCodeRightAway() },
                        )
                        setSelectWalletState()
                    }
            } else {
                tryToUnlockWithAccessCodeRightAway()
                setSelectWalletState()
            }
        }
    }

    private suspend fun tryToUnlockWithAccessCodeRightAway() {
        if (onlyOneHotWalletWithAccessCode()) {
            val hotWalletLockedWithAccessCode = userWalletsListRepository.userWalletsSync()
                .first { it.isLocked && it is UserWallet.Hot } as UserWallet.Hot
            uiState.value = WelcomeUM.Empty
            nonBiometricUnlockWallet(hotWalletLockedWithAccessCode.walletId)
        }
    }

    private fun setSelectWalletState() {
        modelScope.launch {
            if (isRoutedOut || uiState.value is WelcomeUM.SelectWallet) return@launch

            uiState.value = WelcomeUM.SelectWallet(
                wallets = walletsFetcher.userWallets.first(),
                shouldShowUnlockWithBiometricButton = canUnlockWithBiometrics(),
                addWalletClick = ::addWalletClick,
                onUnlockWithBiometricClick = {
                    analyticsEventHandler.send(SignInAnalyticsEvent.ButtonUnlockAllWithBiometric())
                    modelScope.launch {
                        userWalletsListRepository.unlockAllWallets()
                            .onRight {
                                leaveLockScreen(WalletFeatureEntry)
                            }
                            .onLeft { error ->
                                error.handle(
                                    specificWalletId = null,
                                    isFromUnlockAll = true,
                                    onUserCancelled = { /* ignore */ },
                                )
                            }
                    }
                },
            )

            wallets.collectLatest { wallets ->
                updateSelectState {
                    it.copy(wallets = wallets)
                }
            }
        }.saveIn(walletsFetcherJobHolder)
    }

    private fun addWalletClick() {
        analyticsEventHandler.send(SignInAnalyticsEvent.ButtonAddWallet(AnalyticsParam.ScreensSources.SignIn))
        addWalletSheetRequests.tryEmit(Unit)
    }

    inner class AddWalletModelCallbacks : AddWalletComponent.ModelCallbacks {

        override fun onAddCardClick() = scanCard()
    }

    private fun scanCard() {
        modelScope.launch {
            scanCardProcessor.scan(
                config = ScanConfig(
                    analyticsSource = AnalyticsParam.ScreensSources.SignIn,
                    callback = createScanCallback(),
                ),
            )
        }
    }

    private fun createScanCallback(): ScanConfig.Callback = object : ScanConfig.Callback {
        override suspend fun onFailure(error: TangemError) {
            if (!error.silent) {
                val message = error.messageResId
                    ?.let(::resourceReference)
                    ?: stringReference(error.customMessage)

                messageSender.send(SnackbarMessage(message))
            }
        }

        override suspend fun onSuccess(scanResponse: ScanResponse) {
            saveScannedWallet(scanResponse)
        }
    }

    private suspend fun saveScannedWallet(scanResponse: ScanResponse) {
        val userWallet = coldUserWalletBuilderFactory.create(scanResponse = scanResponse).build() ?: return

        saveWalletUseCase.invoke(
            userWallet = userWallet,
            analyticsSource = AnalyticsParam.ScreensSources.SignIn,
        ).onLeft { error ->
            if (error is SaveWalletError.WalletAlreadySaved) {
                userWalletsListRepository.unlock(
                    userWalletId = userWallet.walletId,
                    unlockMethod = UserWalletsListRepository.UnlockMethod.Scan(
                        scanResponse = scanResponse,
                        source = AnalyticsParam.ScreensSources.SignIn,
                    ),
                ).onRight {
                    userWalletsListRepository.select(userWallet.walletId)
                    leaveLockScreen(WalletFeatureEntry)
                }
            }
        }
            .onRight {
                val route = if (addressSyncAvailability.isAvailable(scanResponse)) {
                    OnboardingFeatureEntry(
                        scanResponse = scanResponse,
                        mode = OnboardingFeatureEntry.Mode.AddressSync(
                            userWalletId = userWallet.walletId,
                            isWalletStarted = false,
                        ),
                    )
                } else {
                    WalletFeatureEntry
                }
                leaveLockScreen(route)
            }
    }

    private suspend fun onlyOneHotWalletWithAccessCode(): Boolean {
        val userWallets = userWalletsListRepository.userWalletsSync()
        if (userWallets.size != 1) return false
        val wallet = userWallets.first()
        return wallet is UserWallet.Hot && wallet.isLocked
    }

    private fun onWalletClick(walletId: UserWalletId) {
        // A second tap while the card scan is still running would open one more NFC session
        if (unlockWalletJobHolder.isActive) return

        modelScope.launch {
            val userWallets = userWalletsListRepository.userWalletsSync()
            val userWallet = userWallets.firstOrNull { it.walletId == walletId } ?: return@launch
            trackingContextProxy.addContext(userWallet)
            val signInType = when {
                !userWallet.isLocked -> AnalyticsParam.SignInType.NoSecurity
                userWallet is UserWallet.Cold -> AnalyticsParam.SignInType.Card
                else -> AnalyticsParam.SignInType.AccessCode
            }
            analyticsEventHandler.send(
                event = SignInAnalyticsEvent.ButtonWallet(
                    signInType = signInType,
                    walletsCount = userWallets.size,
                ),
            )
            onUserWalletClick(userWallet)
        }.saveIn(unlockWalletJobHolder)
    }

    private suspend fun onUserWalletClick(userWallet: UserWallet) {
        if (userWallet.isLocked.not()) {
            // If the wallet is not locked, we can proceed to the wallet screen directly
            userWalletsListRepository.select(userWallet.walletId)
            trackSignInEvent(userWallet, AnalyticsParam.SignInType.NoSecurity)
            leaveLockScreen(WalletFeatureEntry)
            return
        }

        if (userWallet is UserWallet.Hot) {
            uiState.value = WelcomeUM.Empty
        }

        nonBiometricUnlockWallet(userWallet.walletId)
        setSelectWalletState()
    }

    private suspend fun canUnlockWithBiometrics(): Boolean {
        return canUseBiometryUseCase.strict() && walletsRepository.useBiometricAuthentication()
    }

    private suspend fun nonBiometricUnlockWallet(userWalletId: UserWalletId) {
        nonBiometricUnlockWalletUseCase(userWalletId, AnalyticsParam.ScreensSources.SignIn)
            .onRight {
                isRoutedOut = true
                userWalletsListRepository.select(userWalletId)
                leaveLockScreen(WalletFeatureEntry)
            }
            .onLeft { error ->
                error.handle(
                    specificWalletId = userWalletId,
                    isFromUnlockAll = false,
                    onUserCancelled = { /* ignore*/ },
                )
            }
    }

    suspend fun UnlockWalletError.handle(
        specificWalletId: UserWalletId?,
        isFromUnlockAll: Boolean,
        onUserCancelled: suspend () -> Unit = { },
    ) {
        unlockWalletErrorHandler.handle(
            error = this,
            isFromUnlockAll = isFromUnlockAll,
            onAlreadyUnlocked = {
                // this should not happen, as we check for locked state before this
                specificWalletId?.let { userWalletsListRepository.select(it) }
                leaveLockScreen(WalletFeatureEntry)
            },
            onUserCancelled = { onUserCancelled() },
            showMessage = uiMessageSender::send,
        )
    }

    private fun leaveLockScreen(route: Route) {
        hasLeftLockScreen = true
        analyticsSessionHandler.onSignedIn()
        router.replaceAll(route)
    }

    /** The add wallet flow leaves the lock screen with its own navigation, so its sign-in is only seen here. */
    override fun onDestroy() {
        if (!hasLeftLockScreen) analyticsSessionHandler.onSignedIn()
        super.onDestroy()
    }

    private fun updateSelectState(block: (WelcomeUM.SelectWallet) -> WelcomeUM.SelectWallet) {
        uiState.update { currentState ->
            if (currentState is WelcomeUM.SelectWallet) {
                block(currentState)
            } else {
                currentState
            }
        }
    }

    private suspend fun trackSignInEvent(userWallet: UserWallet, type: AnalyticsParam.SignInType) {
        val userWallets = userWalletsListRepository.userWalletsSync()
        trackingContextProxy.addContext(userWallet)
        analyticsEventHandler.send(
            event = Basic.SignedIn(
                signInType = type,
                walletsCount = userWallets.size,
                mobileWalletsCount = userWallets.hotWalletsCount(),
                isImported = userWallet.isImported(),
                isBackedUp = isWalletBackedUpUseCase(userWallet),
                completedBackups = getCompletedBackupsUseCase(userWallet),
            ),
        )
    }
}