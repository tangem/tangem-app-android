package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.vault.impl.product.VaultMinDeposit
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.product.depositBlockOf
import com.tangem.features.earn.vault.impl.product.toRejection
import com.tangem.features.earn.vault.impl.product.unwrapBlockOf
import com.tangem.features.earn.vault.impl.product.withdrawBlockOf
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.lastKnown
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import kotlinx.datetime.Instant
import java.math.BigDecimal

internal class VaultRequestChecks(
    private val userWalletId: UserWalletId,
    private val currency: CryptoCurrency,
    private val minDeposit: VaultMinDeposit,
) {

    /** The minimum deposit moves with the gas price, so it is checked at the [fee] the plan is priced at */
    suspend fun validate(
        request: VaultRequest,
        state: VaultMarketState,
        fee: Fee.Ethereum,
    ): Either<EarnSessionError, Unit> = either {
        when (request) {
            is VaultRequest.Deposit -> {
                ensure(request.amount.signum() > 0) { EarnSessionError.Failed() }
                val minimum = ensureNotNull(minDeposit.of(userWalletId, currency, fee)) { EarnSessionError.Failed() }
                ensure(request.amount >= minimum) { EarnSessionError.BelowMinimum(minimum) }
            }
            is VaultRequest.Withdrawal -> {
                val position = ensureNotNull(state.position.lastKnown()?.balance) { EarnSessionError.Failed() }
                val withdrawn = request.amount ?: position
                // A position that shrank after the quote, e.g. from another device, would revert the redeem on-chain
                ensure(withdrawn.signum() > 0 && withdrawn <= position) { EarnSessionError.Failed() }
            }
            is VaultRequest.Unwrap -> ensure(request.owed.signum() > 0) { EarnSessionError.Failed() }
        }
    }

    /**
     * The request of [plan] as the current [state] allows it. Checked against the confirmed fee: a costlier re-prepared
     * plan comes back as Changed and the flow re-prices it. [gaslessBalance] pays a Smart Gas fee instead of the coin.
     */
    suspend fun recheck(
        plan: VaultPlan,
        state: VaultMarketState,
        gaslessBalance: BigDecimal?,
        now: Instant,
    ): Either<EarnSessionError, VaultRequest> = either {
        val fee = ensureNotNull(plan.fee as? Fee.Ethereum) { EarnSessionError.Failed() }
        val feeValue = ensureNotNull(fee.amount.value) { EarnSessionError.Failed() }
        val balance = ensureNotNull(state.balance) { EarnSessionError.Failed() }
        val request = when (plan.batch) {
            is VerifiedVaultBatch.Deposit -> {
                depositBlockOf(state)?.let { raise(it.toRejection()) }
                val amount = ensureNotNull(plan.amount) { EarnSessionError.Failed() }
                ensure(amount + feeValue <= balance) { EarnSessionError.InsufficientBalance }
                VaultRequest.Deposit(amount)
            }
            is VerifiedVaultBatch.Withdrawal -> {
                withdrawBlockOf(state, now)?.let { raise(it.toRejection()) }
                // The withdrawn amount arrives only after the batch: the fee is paid from what the wallet holds now
                ensure(feeValue <= gaslessBalance ?: balance) { EarnSessionError.InsufficientBalance }
                VaultRequest.Withdrawal(plan.amount)
            }
            is VerifiedVaultBatch.Unwrap -> {
                unwrapBlockOf(state)?.let { raise(it.toRejection()) }
                ensure(feeValue <= balance) { EarnSessionError.InsufficientBalance }
                val owed = ensureNotNull(state.position.lastKnown()?.wrappedOwed) { EarnSessionError.Failed() }
                VaultRequest.Unwrap(owed)
            }
        }
        validate(request, state, fee).bind()
        request
    }

    fun ensureWorthSending(plan: VaultPlan): Either<EarnSessionError, Unit> = either {
        val unwrap = plan.batch as? VerifiedVaultBatch.Unwrap ?: return@either
        val feeValue = ensureNotNull(plan.fee.amount.value) { EarnSessionError.Failed() }
        ensure(feeValue < unwrap.amount) { EarnSessionError.Rejected(VaultTexts.unwrapNotWorth) }
    }
}