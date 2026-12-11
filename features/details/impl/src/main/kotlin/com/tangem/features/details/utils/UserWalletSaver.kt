package com.tangem.features.details.utils

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.ensureNotNull
import arrow.core.raise.fold
import arrow.core.raise.recover
import com.tangem.common.core.TangemError
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.popTo
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.isNullOrEmpty
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.domain.card.models.ScanConfig
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.error.SaveWalletError
import com.tangem.domain.common.wallets.error.UnlockWalletError
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.builder.ColdUserWalletBuilder
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.features.details.impl.R
import com.tangem.features.onboarding.v2.addresssync.AddressSyncAvailability
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume

@ModelScoped
@Suppress("LongParameterList")
internal class UserWalletSaver @Inject constructor(
    private val scanCardProcessor: ScanCardProcessor,
    private val saveWalletUseCase: SaveWalletUseCase,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val coldUserWalletBuilderFactory: ColdUserWalletBuilder.Factory,
    private val messageSender: UiMessageSender,
    private val router: Router,
    private val addressSyncAvailability: AddressSyncAvailability,
) {

    suspend fun scanAndSaveUserWallet(scope: CoroutineScope) {
        val response = scanCard(scope)
        response.fold(
            ifLeft = { error ->
                val message = error.message

                if (!message.isNullOrEmpty()) {
                    messageSender.send(SnackbarMessage(message))
                }
            },
            ifRight = { scanResponse ->
                recover(
                    block = {
                        scanResponse ?: return
                        val userWallet = createUserWallet(scanResponse)
                        saveWallet(userWallet, scanResponse)
                    },
                    recover = { throwable ->
                        val message = throwable.message

                        if (!message.isNullOrEmpty()) {
                            messageSender.send(SnackbarMessage(message))
                        }
                    },
                )
            },
        )
    }

    private suspend fun Raise<Error>.saveWallet(userWallet: UserWallet, scanResponse: ScanResponse) {
        fold(
            block = {
                saveWalletUseCase(
                    userWallet = userWallet,
                    analyticsSource = AnalyticsParam.ScreensSources.Settings,
                ).bind()
            },
            recover = { error ->
                when (error) {
                    is SaveWalletError.WalletAlreadySaved -> openSavedWallet(userWallet.walletId, scanResponse)
                    is SaveWalletError.DataError,
                    is SaveWalletError.HotWalletsLimitReached,
                    -> {
                        val messageRef = ensureNotNull(error.messageId?.let(::resourceReference)) {
                            Error.Unknown
                        }

                        raise(Error.Message(messageRef))
                    }
                }
            },
            transform = {
                if (addressSyncAvailability.isAvailable(scanResponse)) {
                    router.push(
                        OnboardingFeatureEntry(
                            scanResponse = scanResponse,
                            mode = OnboardingFeatureEntry.Mode.AddressSync(
                                userWalletId = userWallet.walletId,
                                isWalletStarted = true,
                            ),
                        ),
                    )
                } else {
                    router.popTo<WalletFeatureEntry>()
                }
            },
        )
    }

    private suspend fun openSavedWallet(userWalletId: UserWalletId, scanResponse: ScanResponse) {
        userWalletsListRepository.unlock(
            userWalletId = userWalletId,
            unlockMethod = UserWalletsListRepository.UnlockMethod.Scan(
                scanResponse = scanResponse,
                source = AnalyticsParam.ScreensSources.Settings,
            ),
        ).fold(
            ifLeft = { error ->
                if (error != UnlockWalletError.AlreadyUnlocked) {
                    TangemLogger.e("Unable to unlock the already saved wallet: $error")
                }
                showWalletAlreadySavedDialog()
            },
            ifRight = {
                userWalletsListRepository.select(userWalletId)
                router.popTo<WalletFeatureEntry>()
            },
        )
    }

    private fun showWalletAlreadySavedDialog() {
        messageSender.send(
            message = DialogMessage(
                message = resourceReference(R.string.user_wallet_list_error_wallet_already_saved),
            ),
        )
    }

    private suspend fun Raise<Error>.createUserWallet(response: ScanResponse): UserWallet {
        val userWallet = coldUserWalletBuilderFactory.create(scanResponse = response).build()

        return ensureNotNull(userWallet) { Error.Unknown }
    }

    private suspend fun scanCard(scope: CoroutineScope) = suspendCancellableCoroutine { continuation ->
        scope.launch {
            scanCardProcessor.scan(
                config = ScanConfig(
                    analyticsSource = AnalyticsParam.ScreensSources.Settings,
                    callback = createScanCallback(continuation),
                ),
            )
        }
    }

    private fun createScanCallback(
        continuation: CancellableContinuation<Either<Error, ScanResponse?>>,
    ): ScanConfig.Callback = object : ScanConfig.Callback {
        override suspend fun onOnboardingRequired() {
            continuation.resume(Either.Right(null))
        }

        override suspend fun onCardVerificationFailed() {
            continuation.resume(Either.Right(null))
        }

        override suspend fun onFailure(error: TangemError) {
            val saverError = if (!error.silent) {
                val message = error.messageResId
                    ?.let(::resourceReference)
                    ?: stringReference(error.customMessage)

                Error.Message(message)
            } else {
                Error.Silent
            }
            continuation.resume(Either.Left(saverError))
        }

        override suspend fun onSuccess(scanResponse: ScanResponse) {
            continuation.resume(Either.Right(scanResponse))
        }
    }

    sealed class Error {

        open val message: TextReference? = null

        data object Silent : Error()

        data class Message(override val message: TextReference) : Error()

        data object Unknown : Error() {

            override val message: TextReference = resourceReference(R.string.common_unknown_error)
        }
    }
}