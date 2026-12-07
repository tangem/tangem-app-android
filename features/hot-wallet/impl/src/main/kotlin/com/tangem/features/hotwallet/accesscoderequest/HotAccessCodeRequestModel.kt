package com.tangem.features.hotwallet.accesscoderequest

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.ui.components.fields.PinTextColor
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.settings.CanUseBiometryUseCase
import com.tangem.domain.assetsdiscovery.usecase.StartAssetsDiscoveryUseCase
import com.tangem.domain.wallets.hot.HotWalletAccessCodeAttemptsRepository
import com.tangem.domain.wallets.hot.HotWalletAccessCodeAttemptsRepository.Attempts
import com.tangem.domain.wallets.hot.HotWalletAccessCodeAttemptsRepository.Companion.MAX_FAST_FORWARD_ATTEMPTS
import com.tangem.domain.wallets.hot.HotWalletPasswordRequester
import com.tangem.domain.wallets.usecase.DeleteWalletUseCase
import com.tangem.features.hotwallet.accesscode.ACCESS_CODE_LENGTH
import com.tangem.features.hotwallet.accesscoderequest.entity.HotAccessCodeRequestUM
import com.tangem.features.hotwallet.impl.R
import com.tangem.features.welcome.analytics.ExternalSignInAnalyticsEvents
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@ModelScoped
@Suppress("LongParameterList")
internal class HotAccessCodeRequestModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val hotAccessCodeAttemptsRepository: HotWalletAccessCodeAttemptsRepository,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val deleteWalletUseCase: DeleteWalletUseCase,
    private val canUseBiometryUseCase: CanUseBiometryUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val signInAnalyticsEvents: ExternalSignInAnalyticsEvents,
    private val startAssetsDiscoveryUseCase: StartAssetsDiscoveryUseCase,
) : Model() {

    private val result = MutableStateFlow<HotWalletPasswordRequester.Result?>(null)
    private val currentRequest = MutableStateFlow<HotWalletPasswordRequester.AttemptRequest?>(null)
    private val attemptsRequestJobHolder = JobHolder()
    private val deletionMutex = Mutex()

    private val HotWalletPasswordRequester.AttemptRequest.attemptId
        get() = HotWalletAccessCodeAttemptsRepository.AttemptId(
            hotWalletId = hotWalletId,
            isAuth = isAuthMode,
        )

    val uiState: StateFlow<HotAccessCodeRequestUM>
        field = MutableStateFlow(getInitialState())

    suspend fun show(attemptRequest: HotWalletPasswordRequester.AttemptRequest) {
        if (userWalletExists(attemptRequest.hotWalletId).not()) {
            TangemLogger.e("User wallet with id ${attemptRequest.hotWalletId} does not exist")
            result.value = HotWalletPasswordRequester.Result.Dismiss
            return
        }

        currentRequest.value = attemptRequest
        result.value = null // Reset the result when showing the dialog
        subscribeToAttempts(attemptRequest)
        uiState.update { state ->
            state.copy(
                isShown = true,
                accessCode = "",
                isUseBiometricVisible = attemptRequest.isBiometryButtonVisible(),
                onAccessCodeChange = ::onAccessCodeChange,
            )
        }
    }

    suspend fun waitResult(): HotWalletPasswordRequester.Result {
        return result.filterNotNull().first().also { result.value = null }
    }

    fun dismiss() {
        result.value = HotWalletPasswordRequester.Result.Dismiss
        attemptsRequestJobHolder.cancel()
        dismissState()
    }

    fun dismiss(attemptRequest: HotWalletPasswordRequester.AttemptRequest) {
        if (isCurrentRequest(attemptRequest)) dismiss()
    }

    suspend fun wrongAccessCode(attemptRequest: HotWalletPasswordRequester.AttemptRequest) {
        hotAccessCodeAttemptsRepository.incrementAttempts(attemptRequest.attemptId)
        // The caller re-requests the code right after this returns, which would cancel a deletion still in flight
        if (hotAccessCodeAttemptsRepository.getAttempts(attemptRequest.attemptId).firstOrNull() == Attempts.Deletion) {
            deleteUserWallet(attemptRequest)
            return
        }
        // Reflect the wrong-code UI only if this request still owns the visible dialog.
        if (isCurrentRequest(attemptRequest)) {
            uiState.update { state ->
                state.copy(
                    accessCodeColor = PinTextColor.WrongCode,
                    onAccessCodeChange = {},
                    isUseBiometricVisible = attemptRequest.isBiometryButtonVisible(),
                )
            }
        }
        delay(timeMillis = 500) // Delay to show the wrong access code state
    }

    suspend fun successfulAuthentication(attemptRequest: HotWalletPasswordRequester.AttemptRequest) {
        hotAccessCodeAttemptsRepository.resetAttempts(attemptRequest.hotWalletId)
        if (isCurrentRequest(attemptRequest)) {
            uiState.update { state ->
                state.copy(
                    accessCodeColor = PinTextColor.Success,
                    onAccessCodeChange = {},
                )
            }
        }
        delay(timeMillis = 200) // Delay to show the success state
    }

    private fun isCurrentRequest(attemptRequest: HotWalletPasswordRequester.AttemptRequest): Boolean =
        currentRequest.value?.requestId == attemptRequest.requestId

    private fun getInitialState() = HotAccessCodeRequestUM(
        onDismiss = ::dismiss,
        onAccessCodeChange = ::onAccessCodeChange,
        accessCode = "",
        useBiometricClick = {
            analyticsEventHandler.send(signInAnalyticsEvents.buttonBiometricSignIn())
            dismissState()
            result.value = HotWalletPasswordRequester.Result.UseBiometry
        },
    )

    private fun onAccessCodeChange(accessCode: String) {
        if (accessCode.length > ACCESS_CODE_LENGTH) return

        uiState.update { state ->
            state.copy(
                accessCode = accessCode,
                accessCodeColor = PinTextColor.Primary,
            )
        }

        if (accessCode.length == ACCESS_CODE_LENGTH) {
            uiState.update { state ->
                state.copy(
                    onAccessCodeChange = {},
                    isUseBiometricVisible = false,
                )
            }

            result.value = HotWalletPasswordRequester.Result.EnteredPassword(HotAuth.Password(accessCode.toCharArray()))
        }
    }

    private fun subscribeToAttempts(attemptRequest: HotWalletPasswordRequester.AttemptRequest) {
        val id = attemptRequest.attemptId
        fun remainingSecondsToText(remainingSeconds: Int): TextReference? {
            return if (remainingSeconds > 0) {
                resourceReference(
                    R.string.access_code_check_warining_wait,
                    wrappedList(remainingSeconds),
                )
            } else {
                null
            }
        }

        suspend fun collectAttempts(attempts: Attempts) {
            when (attempts) {
                is Attempts.FastForward -> {
                    if (attempts.count > 0) {
                        uiState.update { state ->
                            state.copy(
                                wrongAccessCodeText = resourceReference(
                                    R.string.access_code_check_warining_lock,
                                    wrappedList(MAX_FAST_FORWARD_ATTEMPTS - attempts.count),
                                ),
                                onAccessCodeChange = ::onAccessCodeChange,
                            )
                        }
                    } else {
                        uiState.update { state ->
                            state.copy(
                                wrongAccessCodeText = null,
                                onAccessCodeChange = ::onAccessCodeChange,
                            )
                        }
                    }
                }
                is Attempts.WithDelay -> {
                    uiState.update { state ->
                        state.copy(
                            wrongAccessCodeText = remainingSecondsToText(attempts.remainingSeconds),
                            onAccessCodeChange = ::onAccessCodeChange.takeIf { attempts.remainingSeconds <= 0 }
                                ?: {},
                        )
                    }
                }
                is Attempts.BeforeDeletion -> {
                    uiState.update { state ->
                        state.copy(
                            wrongAccessCodeText = remainingSecondsToText(attempts.remainingSeconds)
                                ?: resourceReference(
                                    R.string.access_code_check_warining_delete,
                                    wrappedList(attempts.remainingAttemptsCountBeforeDeletion),
                                ),
                            onAccessCodeChange = ::onAccessCodeChange.takeIf { attempts.remainingSeconds <= 0 }
                                ?: {},
                        )
                    }
                }
                Attempts.Deletion -> deleteUserWallet(attemptRequest)
            }
        }

        modelScope.launch {
            hotAccessCodeAttemptsRepository.getAttempts(id)
                .collectLatest { attempts -> collectAttempts(attempts) }
        }.saveIn(attemptsRequestJobHolder)
    }

    private suspend fun userWalletExists(id: HotWalletId): Boolean {
        return userWalletsListRepository.userWalletsSync()
            .any { it is UserWallet.Hot && it.hotWalletId == id }
    }

    private suspend fun deleteUserWallet(expectedRequest: HotWalletPasswordRequester.AttemptRequest) {
        val currentRequest = currentRequest.value ?: return
        // Only delete if the request whose threshold was crossed is still the one owning the dialog.
        if (currentRequest.requestId != expectedRequest.requestId) return

        withContext(NonCancellable) {
            deletionMutex.withLock {
                val userWallet = userWalletsListRepository.userWalletsSync()
                    .firstOrNull { it is UserWallet.Hot && it.hotWalletId == currentRequest.hotWalletId }
                    ?: return@withLock

                startAssetsDiscoveryUseCase.cancel(userWallet.walletId)
                deleteWalletUseCase(userWallet.walletId)
            }
            // The user may have opened another wallet's dialog while the deletion was running
            if (isCurrentRequest(expectedRequest)) dismiss()
        }
    }

    private suspend fun HotWalletPasswordRequester.AttemptRequest.isBiometryButtonVisible(): Boolean =
        hasBiometry && canUseBiometryUseCase.strict()

    private fun dismissState() {
        uiState.update {
            it.copy(isShown = false)
        }
    }
}