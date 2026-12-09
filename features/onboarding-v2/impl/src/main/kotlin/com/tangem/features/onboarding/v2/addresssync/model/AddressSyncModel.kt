package com.tangem.features.onboarding.v2.addresssync.model

import arrow.core.getOrElse
import com.arkivanov.decompose.DelicateDecomposeApi
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.replaceCurrent
import com.tangem.common.core.TangemSdkError
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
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
import com.tangem.features.onboarding.v2.addresssync.navigation.AddressSyncStep
import com.tangem.features.onboarding.v2.impl.R
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.MultiWalletInnerNavigationState
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.title.OnboardingTitle
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(DelicateDecomposeApi::class)
@Suppress("LongParameterList")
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
    paramsContainer: ParamsContainer,
) : Model() {

    private val params = paramsContainer.require<MultiWalletChildParams>()
    private val walletId = (params.parentParams.mode as OnboardingMultiWalletComponent.Mode.AddressSync).userWalletId
    val stackNavigation = StackNavigation<AddressSyncStep>()
    val state: StateFlow<AddressSyncState>
        field = MutableStateFlow<AddressSyncState>(
            value = AddressSyncState.Loading,
        )

    private val currentStep = MutableStateFlow(AddressSyncStep.LOADING)

    init {
        params.innerNavigation.value = MultiWalletInnerNavigationState(
            stackSize = AddressSyncStep.ASK_BIOMETRY.pageNumber,
            stackMaxSize = ADDRESS_SYNC_MAX_STEPS,
        )
        checkSyncRequired()
    }

    fun onIntent(intent: AddressSyncIntent) {
        when (intent) {
            is AddressSyncIntent.Next -> nextScreen(intent)
            AddressSyncIntent.Sync -> startSyncing()
        }
    }

    private fun nextScreen(next: AddressSyncIntent.Next) {
        currentStep.value = next.step
        stackNavigation.replaceCurrent(configuration = next.step)
        updateStepperPage(next)
        updateTitle(next)
        modelScope.launch { tryToSkipNotificationScreen(next.step) }
    }

    fun initConfiguration() {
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

    private fun updateStepperPage(next: AddressSyncIntent.Next) {
        params.innerNavigation.update { innerNavigationState ->
            innerNavigationState.copy(
                stackSize = next.step.pageNumber,
            )
        }
    }

    private fun updateTitle(next: AddressSyncIntent.Next) {
        next.step.stringId?.let { stringId ->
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
            val isSyncRequired = multiWalletAccountListFetcher(
                params = MultiWalletAccountListFetcher.Params(userWalletId = walletId),
            ).fold(
                ifLeft = { false },
                ifRight = { isSyncRequired(getCurrencies()) },
            )

            if (isSyncRequired) {
                state.value = AddressSyncState.Ready()
            } else {
                currentStep.first { it == AddressSyncStep.ADDRESS_SYNC }
                state.value = AddressSyncState.Exit
            }
        }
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
        modelScope.launch {
            val currencies = getCurrencies()
            if (sync(currencies)) {
                modelScope.launch { fetchWalletBalance() }
                nextScreen(AddressSyncIntent.Next(step = AddressSyncStep.SUCCESS))
            } else {
                state.value = AddressSyncState.Ready(isSyncing = false)
            }
        }
    }

    private suspend fun sync(currencies: List<CryptoCurrency>): Boolean {
        return syncWalletOnDeviceInteractor(userWalletId = walletId, currencies = currencies).fold(
            ifLeft = { throwable ->
                handleDerivationError(throwable)
                false
            },
            ifRight = { outcome ->
                when (outcome.derivation) {
                    DerivationOutcome.DERIVED -> outcome.registration == null || ensureLinked(outcome.registration)
                    DerivationOutcome.NOTHING_MISSING -> ensureLinked(outcome.registration)
                    DerivationOutcome.NOTHING_DERIVED -> {
                        uiMessageSender.send(Dialogs.wrongWalletTapped())
                        false
                    }
                }
            },
        )
    }

    private suspend fun ensureLinked(registration: ColdWalletRegistrationOutcome?): Boolean {
        return when (registration) {
            ColdWalletRegistrationOutcome.Registered -> true
            is ColdWalletRegistrationOutcome.Failed -> isLinked() || run {
                showSyncFailed(message = "Unable to register the wallet: ${registration.reason}")
                false
            }
            ColdWalletRegistrationOutcome.Skipped,
            null,
            -> isLinked() || linkWallet()
        }
    }

    private fun handleDerivationError(throwable: Throwable) {
        when (throwable) {
            is TangemSdkError.UserCancelled,
            is TangemSdkError.WalletNotFound,
            -> Unit
            else -> showSyncFailed(message = "Unable to derive the wallet keys", throwable = throwable)
        }
    }

    private suspend fun linkWallet(): Boolean {
        val userWallet = getUserWalletUseCase(walletId).getOrElse { error ->
            showSyncFailed(message = "Unable to get the wallet to link: $error")
            return false
        }

        return linkWalletToDeviceUseCase(userWallet).fold(
            ifLeft = { error ->
                when (error) {
                    WalletLinkError.NotSupported -> true
                    WalletLinkError.Cancelled,
                    WalletLinkError.WrongCard,
                    -> false
                    is WalletLinkError.Failed -> {
                        showSyncFailed(message = "Unable to link the wallet: $error")
                        false
                    }
                }
            },
            ifRight = { true },
        )
    }

    private fun showSyncFailed(message: String, throwable: Throwable? = null) {
        TangemLogger.e(message, throwable)
        uiMessageSender.send(syncFailedDialog())
    }

    private fun syncFailedDialog(): DialogMessage = DialogMessage(
        title = resourceReference(R.string.common_something_went_wrong),
        message = resourceReference(R.string.common_try_again_later),
        firstActionBuilder = {
            EventMessageAction(title = resourceReference(R.string.alert_button_try_again), onClick = ::startSyncing)
        },
        secondActionBuilder = {
            EventMessageAction(
                title = resourceReference(R.string.common_later),
                onClick = { nextScreen(AddressSyncIntent.Next(step = AddressSyncStep.SUCCESS)) },
            )
        },
    )

    private suspend fun fetchWalletBalance() {
        walletBalanceFetcher(WalletBalanceFetcher.Params(userWalletId = walletId))
            .onLeft { TangemLogger.e("Unable to fetch the wallet balance", it) }
    }

    private companion object {
        const val ADDRESS_SYNC_MAX_STEPS = 4
    }
}