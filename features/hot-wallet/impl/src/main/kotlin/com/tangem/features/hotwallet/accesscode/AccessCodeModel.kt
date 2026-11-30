package com.tangem.features.hotwallet.accesscode

import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import com.tangem.common.core.TangemSdkError
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.components.fields.PinTextColor
import com.tangem.core.ui.event.consumedEvent
import com.tangem.core.ui.event.triggeredEvent
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.hotwallet.IsAccessCodeSimpleUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.requireHotWallet
import com.tangem.domain.settings.CanUseBiometryUseCase
import com.tangem.domain.settings.SetAskBiometryShownUseCase
import com.tangem.domain.settings.ShouldShowAskBiometryUseCase
import com.tangem.domain.wallets.hot.HotWalletAccessor
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.ClearHotWalletContextualUnlockUseCase
import com.tangem.domain.wallets.usecase.GetHotWalletContextualUnlockUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.hotwallet.accesscode.entity.AccessCodeUM
import com.tangem.features.hotwallet.impl.R
import com.tangem.hot.sdk.TangemHotSdk
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import kotlin.coroutines.resume

private const val SUCCESS_DISPLAY_DURATION_MS = 400L
private const val ERROR_DISPLAY_DURATION_MS = 500L

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class AccessCodeModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val getHotWalletContextualUnlockUseCase: GetHotWalletContextualUnlockUseCase,
    private val clearHotWalletContextualUnlockUseCase: ClearHotWalletContextualUnlockUseCase,
    private val hotWalletAccessor: HotWalletAccessor,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val walletsRepository: WalletsRepository,
    private val tangemHotSdk: TangemHotSdk,
    private val shouldShowAskBiometryUseCase: ShouldShowAskBiometryUseCase,
    private val setAskBiometryShownUseCase: SetAskBiometryShownUseCase,
    private val canUseBiometryUseCase: CanUseBiometryUseCase,
    private val isAccessCodeSimpleUseCase: IsAccessCodeSimpleUseCase,
    private val uiMessageSender: UiMessageSender,
) : Model() {

    private val params = paramsContainer.require<AccessCodeComponent.Params>()

    private val settingCodeJobHolder = JobHolder()

    /**
     * The PIN field keeps calling the `onAccessCodeChange` of its last composition until the swap to `{}` recomposes,
     * so a completed code can arrive several times; only the first one may be handled.
     */
    private val completedCodeJobHolder = JobHolder()

    internal val uiState: StateFlow<AccessCodeUM>
        field = MutableStateFlow(getInitialState())

    internal fun onResume() {
        if (completedCodeJobHolder.isActive) return

        uiState.update { currentState ->
            currentState.copy(
                onAccessCodeChange = ::onAccessCodeChange,
            )
        }
    }

    private fun getInitialState() = AccessCodeUM(
        accessCode = "",
        accessCodeColor = PinTextColor.Primary,
        onAccessCodeChange = ::onAccessCodeChange,
        isLoading = false,
        isConfirmMode = params.accessCodeToConfirm != null,
    )

    private fun onAccessCodeChange(value: String) {
        val isConfirmMode = uiState.value.isConfirmMode
        val accessCodeLength = uiState.value.accessCodeLength

        if (value.length > accessCodeLength) return
        if (completedCodeJobHolder.isActive || value == uiState.value.accessCode) return

        uiState.update { currentState ->
            currentState.copy(
                accessCode = value,
                accessCodeColor = PinTextColor.Primary,
            )
        }

        if (value.length == accessCodeLength) {
            uiState.update { currentState ->
                currentState.copy(
                    onAccessCodeChange = {},
                )
            }

            if (isConfirmMode) {
                modelScope.launch {
                    if (value == params.accessCodeToConfirm) {
                        setCode(params.userWalletId, params.accessCodeToConfirm)
                    } else {
                        showErrorAndReset()
                    }
                }.saveIn(completedCodeJobHolder)
            } else {
                onNewCodeSet(value)
            }
        }
    }

    private suspend fun setLoadingIfLongJob(job: Job) {
        delay(timeMillis = 2000)

        if (job.isActive) {
            uiState.update { currentState ->
                currentState.copy(
                    isLoading = true,
                )
            }
        }
    }

    private fun onNewCodeSet(accessCode: String) {
        modelScope.launch {
            delay(timeMillis = SUCCESS_DISPLAY_DURATION_MS)

            if (isAccessCodeSimpleUseCase(accessCode)) {
                showSimpleAccessCodeDialog(accessCode)
            } else {
                setNewCode(accessCode)
            }
        }.saveIn(completedCodeJobHolder)
    }

    private fun setNewCode(accessCode: String) {
        params.callbacks.onNewAccessCodeInput(params.userWalletId, accessCode)

        uiState.update { currentState ->
            currentState.copy(
                accessCode = "",
            )
        }
    }

    private fun showSimpleAccessCodeDialog(accessCode: String) {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.access_code_alert_validation_title),
                message = resourceReference(R.string.access_code_alert_validation_description),
                firstAction = EventMessageAction(
                    title = resourceReference(R.string.access_code_alert_validation_cancel),
                    onClick = {
                        uiState.update { currentState ->
                            currentState.copy(
                                onAccessCodeChange = ::onAccessCodeChange,
                                requestFocus = triggeredEvent(Unit, ::consumeRequestFocusEvent),
                            )
                        }
                    },
                ),
                secondAction = EventMessageAction(
                    title = resourceReference(R.string.access_code_alert_validation_ok),
                    onClick = { setNewCode(accessCode) },
                ),
                isDismissable = false,
            ),
        )
    }

    private fun consumeRequestFocusEvent() {
        uiState.update { currentState ->
            currentState.copy(requestFocus = consumedEvent())
        }
    }

    private suspend fun showErrorAndReset() {
        uiState.update { currentState ->
            currentState.copy(
                accessCodeColor = PinTextColor.WrongCode,
            )
        }
        delay(timeMillis = ERROR_DISPLAY_DURATION_MS)
        uiState.update { currentState ->
            currentState.copy(
                accessCode = "",
                accessCodeColor = PinTextColor.Primary,
                onAccessCodeChange = ::onAccessCodeChange,
            )
        }
    }

    private suspend fun setCode(userWalletId: UserWalletId, accessCode: String) = coroutineScope {
        if (settingCodeJobHolder.isActive) {
            return@coroutineScope
        }

        val userWallet = getUserWalletUseCase(userWalletId)
            .getOrElse { error("User wallet with id $userWalletId not found") }
            .requireHotWallet()

        val unlockHotWallet = getOrCreateContextualUnlock(userWallet.hotWalletId)
        if (unlockHotWallet == null) {
            resetAccessCode()
            return@coroutineScope
        }

        tryToAskForBiometry()

        params.callbacks.onAccessCodeUpdateStarted(params.userWalletId)

        val settingCodeJob = launch(dispatchers.main) {
            setCodeOperation(userWallet, unlockHotWallet, accessCode)
            params.callbacks.onAccessCodeUpdated(params.userWalletId, accessCode)
        }.saveIn(settingCodeJobHolder)

        setLoadingIfLongJob(settingCodeJob)
    }

    /**
     * The unlock made before this screen may be stored under another auth type: unlocking a password wallet with
     * biometry enabled switches it to biometry. It may also be gone, cleared by the app lock. Then the user is asked
     * to unlock the wallet again.
     */
    private suspend fun getOrCreateContextualUnlock(hotWalletId: HotWalletId): UnlockHotWallet? {
        val existingUnlock = hotWalletId.allAuthTypeVariants()
            .sortedByDescending { it == hotWalletId }
            .firstNotNullOfOrNull { getHotWalletContextualUnlockUseCase(it).getOrNull() }

        return existingUnlock ?: runSuspendCatching { hotWalletAccessor.unlockContextual(hotWalletId) }
            .onFailure { error ->
                if (error is TangemSdkError.UserCancelled) {
                    TangemLogger.i("Unlock to set an access code was cancelled by the user")
                } else {
                    TangemLogger.e("Unable to unlock the hot wallet to set an access code", error)
                }
            }
            .getOrNull()
    }

    private fun resetAccessCode() {
        uiState.update { currentState ->
            currentState.copy(
                accessCode = "",
                accessCodeColor = PinTextColor.Primary,
                onAccessCodeChange = ::onAccessCodeChange,
            )
        }
    }

    /**
     * Set access code for hot wallet
     * !!! Be aware that order of operations is important here !!!
     */
    private suspend fun setCodeOperation(
        userWallet: UserWallet.Hot,
        unlockHotWallet: UnlockHotWallet,
        accessCode: String,
    ) {
        val newHotWalletIdWithPass = tangemHotSdk.changeAuth(
            unlockHotWallet = unlockHotWallet,
            auth = HotAuth.Password(accessCode.toCharArray()),
        )

        userWalletsListRepository.saveWithoutLock(
            userWallet.copy(hotWalletId = newHotWalletIdWithPass),
            canOverride = true,
        )

        userWalletsListRepository.setLock(
            userWalletId = userWallet.walletId,
            lockMethod = UserWalletsListRepository.LockMethod.AccessCode(accessCode.toCharArray()),
        )

        val resultHotWalletId = if (walletsRepository.requireAccessCode().not() && canUseBiometryUseCase.strict()) {
            val newHotWalletIdWithBiometry = tangemHotSdk.changeAuth(
                unlockHotWallet = unlockHotWallet,
                auth = HotAuth.Biometry,
            )

            userWalletsListRepository.saveWithoutLock(
                userWallet.copy(hotWalletId = newHotWalletIdWithBiometry),
                canOverride = true,
            )
            newHotWalletIdWithBiometry
        } else {
            newHotWalletIdWithPass
        }

        if (walletsRepository.useBiometricAuthentication()) {
            userWalletsListRepository.setLock(
                userWalletId = userWallet.walletId,
                lockMethod = UserWalletsListRepository.LockMethod.Biometric,
            )
        }

        // The resulting id is kept unless it was the one used: the restored wallet sync opens its own unlock under it
        // right after this, and the SDK clears an unlock asynchronously
        unlockHotWallet.walletId.allAuthTypeVariants()
            .filter { it == unlockHotWallet.walletId || it != resultHotWalletId }
            .forEach { clearHotWalletContextualUnlockUseCase(it) }
    }

    private fun HotWalletId.allAuthTypeVariants(): List<HotWalletId> =
        HotWalletId.AuthType.entries.map { authType -> copy(authType = authType) }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun tryToAskForBiometry() {
        if (!shouldAskForBiometry()) return

        suspendCancellableCoroutine { continuation ->
            var isButtonClicked = false
            uiMessageSender.send(
                DialogMessage(
                    title = resourceReference(R.string.common_attention),
                    message = resourceReference(R.string.hot_access_code_set_biometric_ask),
                    firstAction = EventMessageAction(
                        title = resourceReference(R.string.common_allow),
                        onClick = {
                            isButtonClicked = true
                            modelScope.launch {
                                setAskBiometryShownUseCase()
                                walletsRepository.setUseBiometricAuthentication(true)
                                walletsRepository.setRequireAccessCode(false)
                                if (continuation.isActive) {
                                    continuation.resume(Unit)
                                }
                            }
                        },
                    ),
                    secondAction = EventMessageAction(
                        title = resourceReference(R.string.save_user_wallet_agreement_dont_allow),
                        onClick = {
                            isButtonClicked = true
                            modelScope.launch {
                                setAskBiometryShownUseCase()
                                if (continuation.isActive) {
                                    continuation.resume(Unit)
                                }
                            }
                        },
                    ),
                    onDismissRequest = {
                        if (continuation.isActive && isButtonClicked.not()) {
                            continuation.resume(Unit)
                        }
                    },
                ),
            )
        }
    }

    private suspend fun shouldAskForBiometry(): Boolean {
        val canUseBiometry = canUseBiometryUseCase()
        val shouldShowAskBiometry = shouldShowAskBiometryUseCase()

        return canUseBiometry && shouldShowAskBiometry
    }
}