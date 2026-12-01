package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.EarnAmount
import com.tangem.features.earn.product.api.session.EarnFeeSelection
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.product.api.session.EarnPlan
import com.tangem.features.earn.product.api.session.EarnResult
import com.tangem.features.earn.product.api.session.EarnSession
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.product.api.session.EarnSigningStep
import com.tangem.features.earn.product.api.session.EarnTxRef
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.product.api.session.EarnVerification
import com.tangem.features.earn.product.api.session.VerifiedPlan
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.features.earn.vault.impl.product.VAULT_TIMEOUT
import com.tangem.features.earn.vault.impl.product.VaultMinDeposit
import com.tangem.features.earn.vault.impl.product.depositBlockOf
import com.tangem.features.earn.vault.impl.product.vaultMarketKey
import com.tangem.features.earn.vault.impl.product.unwrapBlockOf
import com.tangem.features.earn.vault.impl.product.withdrawBlockOf
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import com.tangem.features.earn.vault.impl.supplier.lastKnown
import com.tangem.features.earn.vault.impl.transaction.VaultBatchSender
import com.tangem.features.earn.vault.impl.transaction.VaultSendError
import com.tangem.features.earn.vault.impl.transaction.VaultSentTransaction
import com.tangem.features.earn.vault.impl.transaction.VaultTransactions
import com.tangem.features.earn.vault.impl.transaction.VaultTxError
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.math.BigInteger
import java.util.concurrent.ConcurrentHashMap

@Suppress("LongParameterList")
internal class VaultSession @AssistedInject constructor(
    @Assisted private val params: EarnProduct.Params,
    private val vaultSupplier: VaultSupplier,
    private val vaultFetcher: VaultFetcher,
    private val transactions: VaultTransactions,
    private val sender: VaultBatchSender,
    private val fees: VaultFees,
    private val minDeposit: VaultMinDeposit,
    private val txTracking: VaultTxTracking,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val toggles: EarnFeatureToggles,
    timeProvider: CurrentTimeProvider,
) : EarnSession {

    private val preparations = VaultPreparations(transactions, timeProvider)

    private val finalResultHashes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Nothing to poll for these: the batch failed before its main step, which the backend registers it under */
    private val stepFailedHashes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The vault currency pays the fee, which only the native coin can */
    private val isNativeCoin = params.currency is CryptoCurrency.Coin

    override suspend fun loadFee(action: EarnFlowAction, amount: EarnAmount?): Either<GetFeeError, TransactionFee> =
        either {
            ensure(toggles.isGauntletVaultEnabled) { GetFeeError.UnknownError }
            val state = ensureNotNull(currentState()) { GetFeeError.UnknownError }
            val request = ensureNotNull(requestOf(action, amount, state)) { GetFeeError.UnknownError }
            val userWallet = getUserWalletUseCase(params.userWalletId).getOrElse { raise(GetFeeError.UnknownError) }
            val preparation = preparations.prepareForFee(
                userWallet = userWallet,
                state = state,
                request = request,
                minDeposit = { minDeposit.of(params.userWalletId, params.currency) },
            ).getOrElse { raise(GetFeeError.UnknownError) }
            val steps = transactions.build(preparation.batch, unpricedFee(params.currency)).getOrElse {
                raise(GetFeeError.UnknownError)
            }
            fees.levels(userWallet, params.currency, steps).bind()
        }

    override suspend fun loadFeeExtended(
        action: EarnFlowAction,
        amount: EarnAmount?,
        feeCurrency: CryptoCurrencyStatus?,
    ): Either<GetFeeError, TransactionFeeExtended> = loadFee(action, amount).map { fee ->
        TransactionFeeExtended(transactionFee = fee, feeTokenId = params.currency.id, nativeFee = fee)
    }

    override suspend fun maxAmount(action: EarnFlowAction): Either<EarnSessionError, BigDecimal> = either {
        ensure(toggles.isGauntletVaultEnabled) { EarnSessionError.Failed() }
        val state = ensureNotNull(currentState()) { EarnSessionError.Failed() }
        val max = when (action) {
            is Deposit -> state.balance
            is Withdraw -> state.position.lastKnown()?.balance
            VaultUnwrap -> state.position.lastKnown()?.wrappedOwed
            else -> null
        }
        ensureNotNull(max) { EarnSessionError.Failed() }
    }

    override suspend fun prepare(
        action: EarnFlowAction,
        amount: EarnAmount?,
        fee: EarnFeeSelection,
    ): Either<EarnSessionError, EarnPlan> = either {
        ensure(toggles.isGauntletVaultEnabled) { EarnSessionError.Failed() }
        val state = ensureNotNull(currentState()) { EarnSessionError.Failed() }
        val block = when (action) {
            is Deposit -> depositBlockOf(state)
            is Withdraw -> withdrawBlockOf(state, preparations.now())
            VaultUnwrap -> unwrapBlockOf(state)
            else -> raise(EarnSessionError.Failed())
        }
        block?.let { raise(it.toRejection()) }
        val request = ensureNotNull(requestOf(action, amount, state)) { EarnSessionError.Failed() }
        ensureValid(request, state)
        val selectedFee = ensureNotNull(fee.fee as? Fee.Ethereum) { EarnSessionError.Failed() }
        val userWallet = getUserWalletUseCase(params.userWalletId).getOrElse { raise(EarnSessionError.Failed()) }

        val preparation = preparations.reuseOrPrepare(userWallet = userWallet, state = state, request = request)
            .mapLeft(VaultTxError::toSessionError)
            .bind()
        plan(action = action, state = state, preparation = preparation, fee = selectedFee, feeType = fee.feeType)
    }

    override suspend fun verify(plan: EarnPlan): EarnVerification {
        val vaultPlan = plan as? VaultPlan ?: return EarnVerification.Rejected(EarnSessionError.Failed())
        return recheck(vaultPlan).fold(ifLeft = EarnVerification::Rejected, ifRight = { it })
    }

    override fun execute(plan: VerifiedPlan): Flow<EarnSigningStep> = flow {
        val vaultPlan = (plan as? VaultVerifiedPlan)?.plan?.takeIf { isNativeCoin }
        val sentResult = vaultPlan?.sentResult()
        val userWallet = getUserWalletUseCase(params.userWalletId).getOrNull()
        if (vaultPlan == null || sentResult == null || userWallet == null) {
            emit(EarnSigningStep.Failed(SendTransactionError.UnknownError()))
            return@flow
        }

        emit(EarnSigningStep.AwaitingConfirmation(stepLabel = null, tx = EarnTxAnalytics()))
        sender.send(
            userWallet = userWallet,
            network = params.currency.network,
            batch = vaultPlan.batch,
            transactions = vaultPlan.transactions,
        ).fold(
            ifLeft = { error -> emitSendFailure(plan = vaultPlan, error = error) },
            ifRight = { sent -> emitSent(plan = vaultPlan, sent = sent, result = sentResult) },
        )
    }

    override fun track(ref: EarnTxRef): Flow<EarnTxStatus> = flow {
        if (ref.id in stepFailedHashes) {
            emit(EarnTxStatus(TxInfo.TransactionStatus.Failed))
            return@flow
        }
        val state = currentState()
        val address = state?.address
        if (state == null || address == null) {
            emit(EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed))
            return@flow
        }

        val target = VaultTrackTarget(
            networkId = state.market.id.networkId,
            address = address,
            vaultId = state.market.id.vaultId,
            txHash = ref.id,
            currency = params.currency,
        )
        val statuses = txTracking.track(target)
        emitAll(if (ref.id in finalResultHashes) statuses.map { it.copy(result = null) } else statuses)
    }

    private suspend fun recheck(plan: VaultPlan): Either<EarnSessionError, EarnVerification> = either {
        ensure(toggles.isGauntletVaultEnabled) { EarnSessionError.Failed() }
        val selectedFee = ensureNotNull(plan.fee as? Fee.Ethereum) { EarnSessionError.Failed() }
        val feeValue = ensureNotNull(plan.fee.amount.value) { EarnSessionError.Failed() }
        val state = ensureNotNull(currentState()) { EarnSessionError.Failed() }
        val balance = ensureNotNull(state.balance) { EarnSessionError.Failed() }
        // Checked against the confirmed fee: a costlier re-prepared plan comes back as Changed and the flow re-prices it
        val request = when (plan.batch) {
            is VerifiedVaultBatch.Deposit -> {
                depositBlockOf(state)?.let { raise(it.toRejection()) }
                val amount = ensureNotNull(plan.amount) { EarnSessionError.Failed() }
                ensure(amount + feeValue <= balance) { EarnSessionError.InsufficientBalance }
                VaultRequest.Deposit(amount)
            }
            is VerifiedVaultBatch.Withdrawal -> {
                withdrawBlockOf(state, preparations.now())?.let { raise(it.toRejection()) }
                // The withdrawn amount arrives only after the batch: the fee is paid from what the wallet holds now
                ensure(feeValue <= balance) { EarnSessionError.InsufficientBalance }
                VaultRequest.Withdrawal(plan.amount).also { ensureValid(it, state) }
            }
            is VerifiedVaultBatch.Unwrap -> {
                unwrapBlockOf(state)?.let { raise(it.toRejection()) }
                ensure(feeValue <= balance) { EarnSessionError.InsufficientBalance }
                val owed = ensureNotNull(state.position.lastKnown()?.wrappedOwed) { EarnSessionError.Failed() }
                VaultRequest.Unwrap(owed).also { ensureValid(it, state) }
            }
        }
        // Checked here, right before signing: the flow calls execute straight after verify, so execute does not recheck
        if (preparations.isQuoteValid(plan.preparedAt)) return@either EarnVerification.Verified(VaultVerifiedPlan(plan))

        val userWallet = getUserWalletUseCase(params.userWalletId).getOrElse { raise(EarnSessionError.Failed()) }
        val fresh = preparations.prepareFresh(userWallet = userWallet, state = state, request = request)
            .mapLeft(VaultTxError::toSessionError)
            .bind()
        val newPlan = plan(
            action = plan.action,
            state = state,
            preparation = fresh,
            fee = selectedFee,
            feeType = plan.feeType,
        )
        if (isRepriced(old = plan, new = newPlan, networkId = params.currency.network.rawId)) {
            EarnVerification.Changed(newPlan)
        } else {
            EarnVerification.Verified(VaultVerifiedPlan(newPlan))
        }
    }

    private suspend fun Raise<EarnSessionError>.ensureValid(request: VaultRequest, state: VaultMarketState) {
        when (request) {
            is VaultRequest.Deposit -> {
                ensure(request.amount.signum() > 0) { EarnSessionError.Failed() }
                val minimum = minDeposit.of(params.userWalletId, params.currency)
                if (minimum != null) ensure(request.amount >= minimum) { EarnSessionError.BelowMinimum(minimum) }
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

    private fun Raise<EarnSessionError>.plan(
        action: EarnFlowAction,
        state: VaultMarketState,
        preparation: VaultPreparation,
        fee: Fee.Ethereum,
        feeType: AnalyticsParam.FeeType,
    ): VaultPlan {
        val steps = transactions.build(preparation.batch, fee).mapLeft(VaultTxError::toSessionError).bind()
        return when (preparation) {
            is VaultPreparation.Deposit -> VaultPlan(
                fee = fee,
                feeType = feeType,
                expectedAmount = preparation.amount,
                rows = vaultDepositRows(state, preparation.amount),
                withdrawMode = null,
                notice = null,
                isEstimate = false,
                action = action,
                amount = preparation.amount,
                batch = preparation.batch,
                transactions = steps,
                preparedAt = preparation.preparedAt,
            )
            is VaultPreparation.Unwrap -> vaultUnwrapPlan(
                action = action,
                preparation = preparation,
                steps = steps,
                fee = fee,
                feeType = feeType,
                currency = params.currency,
            )
            is VaultPreparation.Withdrawal -> vaultWithdrawalPlan(
                action = action,
                preparation = preparation,
                steps = steps,
                fee = fee,
                feeType = feeType,
            )
        }
    }

    private fun VaultPlan.sentResult(): EarnResult? = when (val batch = batch) {
        is VerifiedVaultBatch.Deposit -> amount?.let { vaultDepositingResult(it, params.currency) }
        is VerifiedVaultBatch.Withdrawal -> withdrawingResult(batch, params.currency)
        is VerifiedVaultBatch.Unwrap -> vaultUnwrappingResult(batch.amount, params.currency)
    }

    private suspend fun FlowCollector<EarnSigningStep>.emitSendFailure(plan: VaultPlan, error: VaultSendError) {
        val batch = plan.batch
        val unwrapFailure = (error as? VaultSendError.StepFailed)?.takeIf { it.isUnwrapFailureAfterMainStep(batch) }
        if (batch is VerifiedVaultBatch.Withdrawal && unwrapFailure != null) {
            TangemLogger.e("Vault withdrawal sent, its unwrap failed: ${unwrapFailure.error.getDescription()}")
            emitSent(
                plan = plan,
                sent = unwrapFailure.sent,
                result = plan.unwrapPendingResult(batch, params.currency),
                isFinalResult = true,
            )
            return
        }

        // Steps sent before the failed one changed the balance the next plan is built from
        val stepFailure = error as? VaultSendError.StepFailed
        if (stepFailure != null) refreshPositions()
        val lastSent = stepFailure?.lastSentBeforeMainStep(batch)
        if (stepFailure == null || lastSent == null) {
            emit(EarnSigningStep.Failed(error.toSendTransactionError()))
            return
        }
        // Steps already in the network make a retry of the whole plan unsafe, so the flow shows a result, not a
        // dialog. No Sent: the backend registers nothing under these hashes for the background tracker to follow.
        TangemLogger.e(
            "Vault ${stepFailure.failedStep} step failed after ${stepFailure.sent.size} sent: " +
                stepFailure.error.getDescription(),
        )
        stepFailedHashes += lastSent.txHash
        emit(EarnSigningStep.Done(refOf(lastSent.txHash), vaultStepFailedResult(batch.operation)))
    }

    /** Sent goes first: once the flow knows the hash, it never offers to send the plan again */
    private suspend fun FlowCollector<EarnSigningStep>.emitSent(
        plan: VaultPlan,
        sent: List<VaultSentTransaction>,
        result: EarnResult,
        isFinalResult: Boolean = false,
    ) {
        val hash = sent.firstOrNull { it.type in plan.batch.mainSteps }?.txHash
        if (hash == null) {
            TangemLogger.e("Vault batch sent without its main step")
            emit(EarnSigningStep.Failed(SendTransactionError.UnknownError()))
            return
        }

        val ref = refOf(hash)
        if (isFinalResult) finalResultHashes += hash
        emit(EarnSigningStep.Sent(ref))
        refreshPositions()
        emit(EarnSigningStep.Done(ref, result))
    }

    private fun refOf(hash: String) = EarnTxRef(
        version = TX_REF_VERSION,
        productId = params.productId,
        id = hash,
        userWalletId = params.userWalletId,
        currencyId = params.currency.id,
        createdAt = preparations.now(),
        analytics = EarnTxAnalytics(),
    )

    private suspend fun refreshPositions() {
        vaultFetcher(VaultFetcher.Params(userWalletId = params.userWalletId, currency = params.currency))
            .onLeft { TangemLogger.e("Vault refresh after sending failed", it) }
    }

    private suspend fun currentState(): VaultMarketState? {
        if (!isNativeCoin) return null
        val key = params.vaultMarketKey() ?: return null
        val snapshot = withTimeoutOrNull(VAULT_TIMEOUT) {
            vaultSupplier(params.userWalletId).first { it != VaultSnapshot.Loading }
        }
        return snapshot?.markets?.get(key)
    }

    @AssistedFactory
    interface Factory : EarnSession.Factory {
        override fun create(params: EarnProduct.Params): VaultSession
    }

    private companion object {
        const val TX_REF_VERSION = 1
    }
}

/**
 * The confirmed fee covers only the confirmed calls and their gas, and the user confirmed the withdrawal mode:
 * a withdrawal that turned queued may take days. Only a lower expected amount asks again: the position of
 * an entire withdrawal grows with the yield between quotes
 */
private fun isRepriced(old: VaultPlan, new: VaultPlan, networkId: String): Boolean {
    val oldGas = old.totalGasLimit
    val newGas = new.totalGasLimit
    return !new.hasSameCallsAs(old, networkId) ||
        oldGas == null ||
        newGas == null ||
        newGas > oldGas ||
        new.withdrawMode != old.withdrawMode ||
        isExpectedLower(old = old.expectedAmount, new = new.expectedAmount)
}

private fun isExpectedLower(old: BigDecimal?, new: BigDecimal?): Boolean = old != null && new != null && new < old

/** The step whose hash the backend registers the batch under */
private val VerifiedVaultBatch.mainSteps: Set<EarnVaultStepType>
    get() = when (this) {
        is VerifiedVaultBatch.Deposit -> setOf(EarnVaultStepType.DEPOSIT)
        is VerifiedVaultBatch.Withdrawal -> WITHDRAWAL_MAIN_STEPS
        is VerifiedVaultBatch.Unwrap -> setOf(EarnVaultStepType.UNWRAP)
    }

private fun VaultSendError.StepFailed.isUnwrapFailureAfterMainStep(batch: VerifiedVaultBatch): Boolean =
    failedStep == EarnVaultStepType.UNWRAP && sent.any { it.type in batch.mainSteps }

private fun VaultSendError.StepFailed.lastSentBeforeMainStep(batch: VerifiedVaultBatch): VaultSentTransaction? =
    sent.takeIf { steps -> steps.none { it.type in batch.mainSteps } }?.lastOrNull()

private val VerifiedVaultBatch.operation: VaultOperation
    get() = when (this) {
        is VerifiedVaultBatch.Deposit -> VaultOperation.Deposit
        is VerifiedVaultBatch.Withdrawal,
        // A single-step batch: no step can fail before its main one, so this never names a result
        is VerifiedVaultBatch.Unwrap,
        -> VaultOperation.Withdraw
    }

private fun EarnBlock.toRejection(): EarnSessionError = EarnSessionError.Rejected(reason)

/** Exact deposit amounts come already less the fee */
private fun requestOf(action: EarnFlowAction, amount: EarnAmount?, state: VaultMarketState): VaultRequest? =
    when (action) {
        is Deposit -> when (amount) {
            is EarnAmount.Exact -> amount.value
            EarnAmount.Entire, null -> state.balance
        }?.let(VaultRequest::Deposit)
        is Withdraw -> state.position.lastKnown()?.let { position ->
            VaultRequest.Withdrawal(amount.toWithdrawalAmount(position.balance))
        }
        VaultUnwrap -> state.position.lastKnown()?.let { position -> VaultRequest.Unwrap(position.wrappedOwed) }
        else -> null
    }

/** The steps carry their own gas limits; the price comes with the level the user picks */
private fun unpricedFee(currency: CryptoCurrency): Fee.Ethereum = Fee.Ethereum.Legacy(
    amount = Amount(currencySymbol = currency.symbol, value = BigDecimal.ZERO, decimals = currency.decimals),
    gasLimit = BigInteger.ZERO,
    gasPrice = BigInteger.ZERO,
)