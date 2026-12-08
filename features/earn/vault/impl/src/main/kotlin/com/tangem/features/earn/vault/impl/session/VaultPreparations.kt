package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.right
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.transaction.VaultTransactions
import com.tangem.features.earn.vault.impl.transaction.VaultTxError
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Instant
import java.math.BigDecimal
import java.util.UUID

internal sealed interface VaultRequest {

    data class Deposit(val amount: BigDecimal) : VaultRequest

    data class Withdrawal(val amount: BigDecimal?) : VaultRequest

    data class Unwrap(val owed: BigDecimal) : VaultRequest
}

internal sealed interface VaultPreparation {

    val batch: VerifiedVaultBatch
    val preparedAt: Instant

    data class Deposit(
        val amount: BigDecimal,
        override val batch: VerifiedVaultBatch.Deposit,
        override val preparedAt: Instant,
    ) : VaultPreparation

    data class Withdrawal(
        val amount: BigDecimal?,
        override val batch: VerifiedVaultBatch.Withdrawal,
        override val preparedAt: Instant,
    ) : VaultPreparation

    data class Unwrap(
        val owed: BigDecimal,
        override val batch: VerifiedVaultBatch.Unwrap,
        override val preparedAt: Instant,
    ) : VaultPreparation
}

/** The flow loads the fee for every amount it shows and prepares the last one: that one is not asked twice */
internal class VaultPreparations(
    private val transactions: VaultTransactions,
    private val timeProvider: CurrentTimeProvider,
) {

    private val mutex = Mutex()

    private var last: VaultPreparation? = null

    suspend fun reuseOrPrepare(
        userWallet: UserWallet,
        state: VaultMarketState,
        request: VaultRequest,
    ): Either<VaultTxError, VaultPreparation> = mutex.withLock {
        val cached = last?.takeIf { it.isFor(request) && isQuoteValid(it.preparedAt) }
        cached?.right() ?: prepareNow(userWallet = userWallet, state = state, request = request).onRight { last = it }
    }

    suspend fun prepareFresh(
        userWallet: UserWallet,
        state: VaultMarketState,
        request: VaultRequest,
    ): Either<VaultTxError, VaultPreparation> = mutex.withLock {
        prepareNow(userWallet = userWallet, state = state, request = request).onRight { last = it }
    }

    /**
     * Max passes the whole balance before its fee is known, and the backend rejects that amount; the steps' gas does
     * not depend on the amount, so the fee is priced from a batch for the minimum deposit, never cached for a plan
     */
    suspend fun prepareForFee(
        userWallet: UserWallet,
        state: VaultMarketState,
        request: VaultRequest,
        isEntireBalance: Boolean,
        minDeposit: suspend () -> BigDecimal?,
    ): Either<VaultTxError, VaultPreparation> {
        if (request is VaultRequest.Deposit && isEntireBalance) {
            val minimum = minDeposit()
            if (minimum != null) return prepareMinimum(userWallet, state, minimum)
        }
        val prepared = reuseOrPrepare(userWallet = userWallet, state = state, request = request)
        val isBalanceRejected = request is VaultRequest.Deposit &&
            prepared.leftOrNull() == VaultTxError.Backend(EarnVaultError.InsufficientBalance)
        if (!isBalanceRejected) return prepared
        val minimum = minDeposit() ?: return prepared
        return prepareMinimum(userWallet, state, minimum)
    }

    private suspend fun prepareMinimum(
        userWallet: UserWallet,
        state: VaultMarketState,
        minimum: BigDecimal,
    ): Either<VaultTxError, VaultPreparation> = mutex.withLock {
        prepareNow(userWallet = userWallet, state = state, request = VaultRequest.Deposit(minimum))
    }

    fun now(): Instant = Instant.fromEpochMilliseconds(timeProvider.nowMillis())

    fun isQuoteValid(preparedAt: Instant): Boolean = now() - preparedAt <= VaultPlan.QUOTE_TTL

    private suspend fun prepareNow(
        userWallet: UserWallet,
        state: VaultMarketState,
        request: VaultRequest,
    ): Either<VaultTxError, VaultPreparation> = when (request) {
        is VaultRequest.Deposit -> transactions.prepareDeposit(userWallet, state, request.amount)
            .map { batch -> VaultPreparation.Deposit(amount = request.amount, batch = batch, preparedAt = now()) }
        is VaultRequest.Withdrawal -> transactions.prepareWithdraw(userWallet, state, request.amount)
            .map { batch -> VaultPreparation.Withdrawal(amount = request.amount, batch = batch, preparedAt = now()) }
        is VaultRequest.Unwrap -> transactions
            .prepareUnwrap(
                userWallet = userWallet,
                state = state,
                owed = request.owed,
                batchId = UUID.randomUUID().toString(),
            )
            .map { batch -> VaultPreparation.Unwrap(owed = request.owed, batch = batch, preparedAt = now()) }
    }
        .onLeft { TangemLogger.e("Vault $request not prepared: $it") }

    private fun VaultPreparation.isFor(request: VaultRequest): Boolean = when (this) {
        is VaultPreparation.Deposit -> request is VaultRequest.Deposit && amount.compareTo(request.amount) == 0
        is VaultPreparation.Withdrawal -> request is VaultRequest.Withdrawal && amount.isSameAmountAs(request.amount)
        is VaultPreparation.Unwrap -> request is VaultRequest.Unwrap && owed.compareTo(request.owed) == 0
    }

    private fun BigDecimal?.isSameAmountAs(other: BigDecimal?): Boolean =
        if (this == null || other == null) this == other else compareTo(other) == 0
}