package com.tangem.tap.domain.tasks.tangempay

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.common.CompletionResult
import com.tangem.common.core.CardSession
import com.tangem.common.core.CardSessionRunnable
import com.tangem.common.core.CompletionCallback
import com.tangem.common.core.TangemSdkError
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.operations.derivation.DeriveMultipleWalletPublicKeysTask
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import com.tangem.tap.domain.tasks.product.ColdWalletRegistrationHost
import com.tangem.tap.domain.tasks.product.InSessionColdWalletRegistration
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

internal class DeriveWalletKeysAndTangemPayTask(
    private val scanResponse: ScanResponse,
    private val derivations: Map<ByteArrayKey, List<DerivationPath>>,
    private val tangemPayTask: CardSessionRunnable<TangemPayInitialData>?,
) : CardSessionRunnable<DeriveWalletKeysAndTangemPayTask.Result>, ColdWalletRegistrationHost {

    override var coldWalletRegistration: InSessionColdWalletRegistration? = null

    override fun run(session: CardSession, callback: CompletionCallback<Result>) {
        session.scope.launch {
            val result = runSuspendCatching { runSuspend(session) }
                .getOrElse { error -> CompletionResult.Failure(TangemSdkError.ExceptionError(error)) }
            callback(result)
        }
    }

    private suspend fun runSuspend(session: CardSession): CompletionResult<Result> {
        return when (val walletKeys = deriveWalletKeys(session)) {
            is CompletionResult.Failure -> CompletionResult.Failure(walletKeys.error)
            is CompletionResult.Success -> {
                registerColdWallet(session)
                CompletionResult.Success(
                    Result(
                        walletDerivedKeys = walletKeys.data,
                        tangemPay = produceTangemPayData(session),
                    ),
                )
            }
        }
    }

    private suspend fun deriveWalletKeys(
        session: CardSession,
    ): CompletionResult<Map<ByteArrayKey, ExtendedPublicKeysMap>> {
        if (derivations.values.none(List<DerivationPath>::isNotEmpty)) return CompletionResult.Success(emptyMap())

        return when (val result = session.await(DeriveMultipleWalletPublicKeysTask(derivations))) {
            is CompletionResult.Failure -> CompletionResult.Failure(result.error)
            is CompletionResult.Success -> CompletionResult.Success(result.data.entries)
        }
    }

    private suspend fun registerColdWallet(session: CardSession) {
        val registration = coldWalletRegistration ?: return
        val registered = CompletableDeferred<Unit>()
        registration.register(session, scanResponse) { registered.complete(Unit) }
        registered.await()
    }

    private suspend fun produceTangemPayData(session: CardSession): Either<Throwable, TangemPayInitialData>? {
        val task = tangemPayTask ?: return null
        return when (val result = session.await(task)) {
            is CompletionResult.Failure -> result.error.left()
            is CompletionResult.Success -> result.data.right()
        }
    }

    private suspend fun <T> CardSession.await(task: CardSessionRunnable<T>): CompletionResult<T> {
        val deferred = CompletableDeferred<CompletionResult<T>>()
        task.run(session = this, callback = deferred::complete)
        return deferred.await()
    }

    data class Result(
        val walletDerivedKeys: Map<ByteArrayKey, ExtendedPublicKeysMap>,
        val tangemPay: Either<Throwable, TangemPayInitialData>?,
    )
}