package com.tangem.features.onboarding.v2.addresssync.model

import arrow.core.Either
import arrow.core.getOrElse
import com.arkivanov.decompose.DelicateDecomposeApi
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.replaceCurrent
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.settings.CanUseBiometryUseCase
import com.tangem.domain.settings.ShouldAskPermissionUseCase
import com.tangem.domain.settings.ShouldShowAskBiometryUseCase
import com.tangem.domain.tokens.MultiWalletAccountListFetcher
import com.tangem.domain.tokens.wallet.WalletBalanceFetcher
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.usecase.DerivationOutcome
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.GetWalletLinkStatusUseCase
import com.tangem.domain.wallets.usecase.LinkWalletToDeviceUseCase
import com.tangem.features.onboarding.v2.addresssync.interactor.SyncWalletOnDeviceInteractor
import com.tangem.features.onboarding.v2.addresssync.interactor.SyncWalletOnDeviceInteractor.WalletSyncOutcome
import com.tangem.features.onboarding.v2.addresssync.navigation.AddressSyncStep
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent.ExistingWallet
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent.ExistingWallet.SyncFinished
import com.tangem.features.onboarding.v2.entry.impl.analytics.OnboardingEntryEvent
import com.tangem.features.onboarding.v2.entry.impl.analytics.OnboardingEntryEvent.Biometric
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.MultiWalletInnerNavigationState
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.title.OnboardingTitle
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import com.tangem.sdk.api.experiments.SimpleRestoreExperiments
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(DelicateDecomposeApi::class)
@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class AddressSyncModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val shouldShowAskBiometryUseCase: ShouldShowAskBiometryUseCase,
    private val canUseBiometryUseCase: CanUseBiometryUseCase,
    private val shouldAskPermissionUseCase: ShouldAskPermissionUseCase,
    private val multiWalletAccountListFetcher: MultiWalletAccountListFetcher,
    private val singleAccountListSupplier: SingleAccountListSupplier,
    private val syncWalletOnDeviceInteractor: SyncWalletOnDeviceInteractor,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val getWalletLinkStatusUseCase: GetWalletLinkStatusUseCase,
    private val linkWalletToDeviceUseCase: LinkWalletToDeviceUseCase,
    private val walletBalanceFetcher: WalletBalanceFetcher,
    private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val currentTimeProvider: CurrentTimeProvider,
    simpleRestoreExperiments: SimpleRestoreExperiments,
    paramsContainer: ParamsContainer,
) : Model() {

    private val params = paramsContainer.require<MultiWalletChildParams>()
    private val walletId = (params.parentParams.mode as OnboardingMultiWalletComponent.Mode.AddressSync).userWalletId
    private val isSyncStepEnabled = simpleRestoreExperiments.isActivatedWalletSyncEnabled
    val stackNavigation = StackNavigation<AddressSyncStep>()
    val state: StateFlow<AddressSyncState>
        field = MutableStateFlow<AddressSyncState>(
            value = AddressSyncState.Loading,
        )

    private val currentStep = MutableStateFlow(AddressSyncStep.LOADING)
    private var isSynced = false
    private var syncAttemptNumber = 0
    private var isOnboardingFinishedSent = false
    private var isFirstStepRequested = false
    private var isAccountListLoadFailed = false

    init {
        params.innerNavigation.value = MultiWalletInnerNavigationState(
            stackSize = AddressSyncStep.ASK_BIOMETRY.pageNumber,
            stackMaxSize = AddressSyncStep.SUCCESS.stepperPage(),
        )
        if (isSyncStepEnabled) {
            checkSyncRequired()
            sendSyncScreenOpenedWhenShown()
        }
    }

    fun onIntent(intent: AddressSyncIntent) {
        when (intent) {
            is AddressSyncIntent.Next -> nextScreen(intent)
            is AddressSyncIntent.BiometryAnswered -> onBiometryAnswered(intent.isAllowed)
            AddressSyncIntent.Sync -> onSyncClick()
            AddressSyncIntent.Finish -> {
                if (!isOnboardingFinishedSent) analyticsEventHandler.send(ExistingWallet.ButtonFinish(isSynced))
                sendOnboardingFinished()
            }
            AddressSyncIntent.ExitFromDone -> sendOnboardingFinished()
        }
    }

    private fun nextScreen(next: AddressSyncIntent.Next) {
        val step = if (next.step == AddressSyncStep.ADDRESS_SYNC && !isSyncStepEnabled) {
            AddressSyncStep.SUCCESS
        } else {
            next.step
        }
        step.screenOpenedEvent(isSynced)?.let(analyticsEventHandler::send)
        showStep(step)
    }

    private fun sendSyncScreenOpenedWhenShown() {
        modelScope.launch {
            combine(currentStep, state) { step, syncState ->
                step == AddressSyncStep.ADDRESS_SYNC && syncState is AddressSyncState.Ready
            }.first { isShown -> isShown }
            analyticsEventHandler.send(ExistingWallet.SyncScreenOpened())
        }
    }

    private fun onBiometryAnswered(isAllowed: Boolean) {
        val biometryState = if (isAllowed) Biometric.State.On else Biometric.State.Off
        analyticsEventHandler.send(
            Biometric(state = biometryState, source = AnalyticsParam.ScreensSources.ExistingWallet),
        )
        nextScreen(AddressSyncIntent.Next(step = AddressSyncStep.ASK_NOTIFICATIONS))
    }

    private fun onSyncClick() {
        if (state.value != AddressSyncState.Ready(isSyncing = false)) return

        analyticsEventHandler.send(ExistingWallet.ButtonSyncWallet())
        startSyncing()
    }

    private fun sendOnboardingFinished() {
        if (isOnboardingFinishedSent) return

        isOnboardingFinishedSent = true
        analyticsEventHandler.send(
            OnboardingAnalyticsEvent.Onboarding.Finished(source = AnalyticsParam.ScreensSources.ExistingWallet),
        )
    }

    private fun showStep(step: AddressSyncStep) {
        currentStep.value = step
        stackNavigation.replaceCurrent(configuration = step)
        updateStepperPage(step)
        updateTitle(step)
        modelScope.launch { tryToSkipNotificationScreen(step) }
    }

    fun initConfiguration() {
        val shownStep = currentStep.value
        when {
            shownStep != AddressSyncStep.LOADING -> {
                showStep(shownStep)
                if (isAccountListLoadFailed) showAccountListLoadFailed()
            }
            !isFirstStepRequested -> {
                isFirstStepRequested = true
                showFirstStep()
            }
        }
    }

    private fun showFirstStep() {
        modelScope.launch {
            val shouldShowAskBiometry = canUseBiometryUseCase.strict() && shouldShowAskBiometryUseCase()
            val shouldShowAskNotification = shouldAskPermissionUseCase(PUSH_PERMISSION)
            val step = when {
                !shouldShowAskBiometry && !shouldShowAskNotification -> AddressSyncStep.ADDRESS_SYNC
                !shouldShowAskBiometry -> AddressSyncStep.ASK_NOTIFICATIONS
                else -> AddressSyncStep.ASK_BIOMETRY
            }
            nextScreen(AddressSyncIntent.Next(step))
        }
    }

    private suspend fun tryToSkipNotificationScreen(step: AddressSyncStep) {
        when (step) {
            AddressSyncStep.ASK_NOTIFICATIONS -> {
                val shouldShowAskNotification = shouldAskPermissionUseCase(PUSH_PERMISSION)
                if (shouldShowAskNotification.not()) {
                    nextScreen(AddressSyncIntent.Next(step = AddressSyncStep.ADDRESS_SYNC))
                }
            }
            AddressSyncStep.LOADING,
            AddressSyncStep.ASK_BIOMETRY,
            AddressSyncStep.ADDRESS_SYNC,
            AddressSyncStep.SUCCESS,
            -> Unit
        }
    }

    private fun updateStepperPage(step: AddressSyncStep) {
        params.innerNavigation.update { innerNavigationState ->
            innerNavigationState.copy(
                stackSize = step.stepperPage(),
            )
        }
    }

    private fun AddressSyncStep.stepperPage(): Int {
        return if (this == AddressSyncStep.SUCCESS && !isSyncStepEnabled) {
            AddressSyncStep.ADDRESS_SYNC.pageNumber
        } else {
            pageNumber
        }
    }

    private fun updateTitle(step: AddressSyncStep) {
        step.stringId?.let { stringId ->
            params.parentParams.titleProvider.changeTitle(
                title = OnboardingTitle(
                    text = resourceReference(stringId),
                    shouldForceTitle = true,
                ),
            )
        }
    }

    private fun checkSyncRequired() {
        modelScope.launch {
            multiWalletAccountListFetcher(
                params = MultiWalletAccountListFetcher.Params(userWalletId = walletId),
            ).fold(
                ifLeft = { throwable ->
                    currentStep.first { it == AddressSyncStep.ADDRESS_SYNC }
                    TangemLogger.e("Unable to fetch the account list", throwable)
                    isAccountListLoadFailed = true
                    showAccountListLoadFailed()
                },
                ifRight = { _ ->
                    if (isSyncRequired(getCurrencies())) {
                        state.value = AddressSyncState.Ready()
                    } else {
                        currentStep.first { it == AddressSyncStep.ADDRESS_SYNC }
                        isSynced = true
                        openDone()
                    }
                },
            )
        }
    }

    private fun showAccountListLoadFailed() {
        uiMessageSender.send(
            syncFailedDialog(
                onRetry = {
                    isAccountListLoadFailed = false
                    checkSyncRequired()
                },
                onLater = {
                    isAccountListLoadFailed = false
                    openDone()
                },
                isDismissable = false,
            ),
        )
    }

    private suspend fun getCurrencies(): List<CryptoCurrency> {
        return singleAccountListSupplier.getSyncOrNull(walletId)
            ?.flattenCurrencies()
            .orEmpty()
    }

    private suspend fun isSyncRequired(currencies: List<CryptoCurrency>): Boolean {
        return syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, currencies) || !isLinked()
    }

    private suspend fun isLinked(): Boolean = getWalletLinkStatusUseCase(walletId).first()

    private fun startSyncing() {
        if (state.value != AddressSyncState.Ready(isSyncing = false)) return

        state.value = AddressSyncState.Ready(isSyncing = true)
        syncAttemptNumber++
        modelScope.launch {
            val startedAtMillis = currentTimeProvider.nowMillis()
            val accountList = singleAccountListSupplier.getSyncOrNull(walletId)
            val attempt = SyncAttempt(
                number = syncAttemptNumber,
                missingKeysBefore = syncWalletOnDeviceInteractor.countMissingKeysByAccount(walletId, accountList),
            )
            val result = sync(accountList?.flattenCurrencies().orEmpty(), attempt)
            val durationMillis = currentTimeProvider.nowMillis() - startedAtMillis
            if (result == AddressSyncResult.Synced) {
                modelScope.launch { fetchWalletBalance() }
                isSynced = true
                openDone()
            } else {
                state.value = AddressSyncState.Ready(isSyncing = false)
            }
            sendSyncFinished(
                result = result,
                attempt = attempt,
                durationMillis = durationMillis,
                accountList = accountList,
            )
        }
    }

    private suspend fun sync(currencies: List<CryptoCurrency>, attempt: SyncAttempt): AddressSyncResult {
        return syncWalletOnDeviceInteractor(userWalletId = walletId, currencies = currencies).fold(
            ifLeft = { throwable ->
                if (throwable is TangemSdkError) attempt.tapsCount++
                handleDerivationError(throwable)
            },
            ifRight = { outcome ->
                if (outcome.isCardTapped) attempt.tapsCount++
                attempt.isTangemPaySynced = outcome.isTangemPaySynced
                when {
                    outcome.derivation == DerivationOutcome.NOTHING_DERIVED -> {
                        uiMessageSender.send(Dialogs.wrongWalletTapped())
                        AddressSyncResult.Failed()
                    }
                    outcome.isTangemPaySynced == false -> {
                        showSyncFailed(message = "Unable to sync Tangem Pay")
                        AddressSyncResult.TangemPayFailed
                    }
                    else -> ensureLinked(outcome, attempt)
                }
            },
        )
    }

    private suspend fun ensureLinked(outcome: WalletSyncOutcome, attempt: SyncAttempt): AddressSyncResult {
        return if (outcome.derivation == DerivationOutcome.DERIVED && outcome.registration == null) {
            AddressSyncResult.Synced
        } else {
            ensureLinked(outcome.registration, attempt)
        }
    }

    private suspend fun ensureLinked(
        registration: ColdWalletRegistrationOutcome?,
        attempt: SyncAttempt,
    ): AddressSyncResult {
        return when {
            registration == ColdWalletRegistrationOutcome.Registered || isLinked() -> AddressSyncResult.Synced
            registration is ColdWalletRegistrationOutcome.Failed -> {
                showSyncFailed(message = "Unable to register the wallet: ${registration.reason}")
                AddressSyncResult.Failed()
            }
            else -> linkWallet(attempt)
        }
    }

    private fun handleDerivationError(throwable: Throwable): AddressSyncResult {
        return when (throwable) {
            is TangemSdkError.UserCancelled -> AddressSyncResult.Cancelled
            is TangemSdkError.WalletNotFound -> AddressSyncResult.Failed(throwable.code)
            else -> {
                showSyncFailed(message = "Unable to derive the wallet keys", throwable = throwable)
                AddressSyncResult.Failed((throwable as? TangemSdkError)?.code)
            }
        }
    }

    private suspend fun linkWallet(attempt: SyncAttempt): AddressSyncResult {
        val userWallet = getUserWalletUseCase(walletId).getOrElse { error ->
            showSyncFailed(message = "Unable to get the wallet to link: $error")
            return AddressSyncResult.Failed()
        }
        val linkResult = linkWalletToDeviceUseCase(userWallet)
        if (userWallet is UserWallet.Cold && linkResult.isCardTapped()) {
            if (attempt.tapsCount > 0) analyticsEventHandler.send(ExistingWallet.SyncIncomplete(attempt.number))
            attempt.tapsCount++
        }

        return linkResult.fold(
            ifLeft = { error ->
                when (error) {
                    WalletLinkError.NotSupported -> AddressSyncResult.Synced
                    WalletLinkError.Cancelled -> AddressSyncResult.Cancelled
                    WalletLinkError.WrongCard -> AddressSyncResult.Failed()
                    is WalletLinkError.Failed -> {
                        showSyncFailed(message = "Unable to link the wallet: $error")
                        AddressSyncResult.Failed()
                    }
                }
            },
            ifRight = { AddressSyncResult.Synced },
        )
    }

    private suspend fun sendSyncFinished(
        result: AddressSyncResult,
        attempt: SyncAttempt,
        durationMillis: Long,
        accountList: AccountList?,
    ) {
        if (result == AddressSyncResult.Cancelled) return

        val missingKeysAfter = syncWalletOnDeviceInteractor.countMissingKeysByAccount(walletId, accountList)
        analyticsEventHandler.send(
            syncFinishedEvent(
                result = result,
                attempt = attempt,
                durationMillis = durationMillis,
                missingKeysAfter = missingKeysAfter,
            ),
        )
    }

    private fun showSyncFailed(message: String, throwable: Throwable? = null) {
        TangemLogger.e(message, throwable)
        val attemptNumber = syncAttemptNumber
        uiMessageSender.send(
            syncFailedDialog(
                onRetry = {
                    analyticsEventHandler.send(ExistingWallet.ButtonTryAgain(attemptNumber))
                    startSyncing()
                },
                onLater = {
                    analyticsEventHandler.send(ExistingWallet.ButtonLater(attemptNumber))
                    openDone()
                },
            ),
        )
    }

    private fun openDone() {
        nextScreen(AddressSyncIntent.Next(step = AddressSyncStep.SUCCESS))
    }

    private suspend fun fetchWalletBalance() {
        walletBalanceFetcher(WalletBalanceFetcher.Params(userWalletId = walletId))
            .onLeft { TangemLogger.e("Unable to fetch the wallet balance", it) }
    }
}

private fun syncFailedDialog(onRetry: () -> Unit, onLater: () -> Unit, isDismissable: Boolean = true): DialogMessage =
    DialogMessage(
        title = resourceReference(R.string.common_something_went_wrong),
        message = resourceReference(R.string.common_try_again_later),
        isDismissable = isDismissable,
        firstActionBuilder = {
            EventMessageAction(title = resourceReference(R.string.alert_button_try_again), onClick = onRetry)
        },
        secondActionBuilder = {
            EventMessageAction(title = resourceReference(R.string.common_later), onClick = onLater)
        },
    )

private fun AddressSyncStep.screenOpenedEvent(isSynced: Boolean): AnalyticsEvent? = when (this) {
    AddressSyncStep.ASK_BIOMETRY -> OnboardingEntryEvent.BiometricScreenOpened(
        source = AnalyticsParam.ScreensSources.ExistingWallet,
    )
    AddressSyncStep.SUCCESS -> ExistingWallet.DoneScreenOpened(isSynced)
    AddressSyncStep.LOADING,
    AddressSyncStep.ASK_NOTIFICATIONS,
    AddressSyncStep.ADDRESS_SYNC,
    -> null
}

private fun syncFinishedEvent(
    result: AddressSyncResult,
    attempt: SyncAttempt,
    durationMillis: Long,
    missingKeysAfter: List<Int>,
): SyncFinished {
    val failedAccountsCount = missingKeysAfter.count { it > 0 }
    val eventResult = when {
        result is AddressSyncResult.Failed -> SyncFinished.Result.Failed
        failedAccountsCount > 0 || result == AddressSyncResult.TangemPayFailed -> SyncFinished.Result.Partial
        else -> SyncFinished.Result.Success
    }
    return SyncFinished(
        result = eventResult,
        tapsCount = attempt.tapsCount,
        durationMillis = durationMillis,
        tokensCount = (attempt.missingKeysBefore.sum() - missingKeysAfter.sum()).coerceAtLeast(0),
        failedAccountsCount = failedAccountsCount,
        isTangemPaySynced = attempt.isTangemPaySynced,
        errorCode = (result as? AddressSyncResult.Failed)?.errorCode,
    )
}

private class SyncAttempt(val number: Int, val missingKeysBefore: List<Int>) {
    var tapsCount = 0
    var isTangemPaySynced: Boolean? = null
}

private fun Either<WalletLinkError, Boolean>.isCardTapped(): Boolean = fold(
    ifLeft = { error ->
        when (error) {
            WalletLinkError.Cancelled,
            WalletLinkError.WrongCard,
            -> true
            WalletLinkError.NotSupported -> false
            is WalletLinkError.Failed -> error.stage == WalletLinkError.Failed.Stage.Prepare ||
                error.stage == WalletLinkError.Failed.Stage.Submit
        }
    },
    ifRight = { isRegistered -> isRegistered },
)