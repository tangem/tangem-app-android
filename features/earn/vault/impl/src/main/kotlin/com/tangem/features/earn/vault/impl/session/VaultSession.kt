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
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.isGasless
import com.tangem.domain.transaction.models.paidIn
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.product.api.analytics.EarnScreenAnalytics
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.analytics.EarnTxOperation
import com.tangem.features.earn.product.api.analytics.EarnUsdValuation
import com.tangem.features.earn.product.api.analytics.earnTxAnalytics
import com.tangem.features.earn.product.api.analytics.sendTxSendFailed
import com.tangem.features.earn.product.api.analytics.sendTxSent
import com.tangem.features.earn.product.api.analytics.sendTxSigned
import com.tangem.features.earn.product.api.product.EarnHowItWorks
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
import com.tangem.features.earn.vault.impl.analytics.vaultAnalytics
import com.tangem.features.earn.vault.impl.product.VAULT_TIMEOUT
import com.tangem.features.earn.vault.impl.product.VaultMinDeposit
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.product.depositBlockOf
import com.tangem.features.earn.vault.impl.product.isHeld
import com.tangem.features.earn.vault.impl.product.toRejection
import com.tangem.features.earn.vault.impl.product.totalBalance
import com.tangem.features.earn.vault.impl.product.unwrapBlockOf
import com.tangem.features.earn.vault.impl.product.vaultHowItWorks
import com.tangem.features.earn.vault.impl.product.vaultMarketKey
import com.tangem.features.earn.vault.impl.product.vaultName
import com.tangem.features.earn.vault.impl.product.withdrawBlockOf
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.features.earn.vault.impl.supplier.VaultDepositLocks
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import com.tangem.features.earn.vault.impl.supplier.lastKnown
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

@Suppress("LongParameterList", "LargeClass")
internal class VaultSession @AssistedInject constructor(
    @Assisted private val params: EarnProduct.Params,
    private val vaultSupplier: VaultSupplier,
    private val vaultFetcher: VaultFetcher,
    private val transactions: VaultTransactions,
    private val sender: VaultTxSender,
    private val fees: VaultFees,
    private val gaslessFees: VaultGaslessFees,
    private val minDeposit: VaultMinDeposit,
    private val txTracking: VaultTxTracking,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val toggles: EarnFeatureToggles,
    private val sentResults: VaultSentResults,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val usdValuation: EarnUsdValuation,
    private val depositLocks: VaultDepositLocks,
    timeProvider: CurrentTimeProvider,
) : EarnSession {

    private val preparations = VaultPreparations(transactions, timeProvider)

    private val plans = VaultPlanFactory(transactions, params.currency)

    private val checks = VaultRequestChecks(params.userWalletId, params.currency, minDeposit)

    private val finalResultHashes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Withdrawals sent by this session, whose tracked results keep the period and fee rows */
    private val sentWithdrawals: MutableMap<String, VaultWithdrawalInfo> = ConcurrentHashMap()

    /** The vault currency pays the fee, which only the native coin can */
    private val isNativeCoin = params.currency is CryptoCurrency.Coin

    override suspend fun loadFee(action: EarnFlowAction, amount: EarnAmount?): Either<GetFeeError, TransactionFee> =
        priceBatch(action, amount).map(PricedBatch::levels)

    override suspend fun loadFeeExtended(
        action: EarnFlowAction,
        amount: EarnAmount?,
        feeCurrency: CryptoCurrencyStatus?,
    ): Either<GetFeeError, TransactionFeeExtended> = either {
        val priced = priceBatch(action, amount).bind()
        val levels = priced.levels
        if (!action.isGaslessAllowed) return@either levels.paidIn(params.currency)
        val normal = ensureNotNull(levels.normal as? Fee.Ethereum) { GetFeeError.UnknownError }
        val steps = transactions.build(priced.batch, normal).getOrElse { raise(GetFeeError.UnknownError) }
        gaslessFees.quote(
            userWallet = priced.userWallet,
            currency = params.currency,
            levels = levels,
            steps = steps,
            feeToken = feeCurrency,
        ).bind()
    }

    private suspend fun priceBatch(action: EarnFlowAction, amount: EarnAmount?): Either<GetFeeError, PricedBatch> =
        either {
            ensure(toggles.isGauntletVaultEnabled) { GetFeeError.UnknownError }
            val state = ensureNotNull(currentState()) { GetFeeError.UnknownError }
            val request = ensureNotNull(requestOf(action, amount, state)) { GetFeeError.UnknownError }
            val userWallet = getUserWalletUseCase(params.userWalletId).getOrElse { raise(GetFeeError.UnknownError) }
            val preparation = preparations.prepareForFee(
                userWallet = userWallet,
                state = state,
                request = request,
                isEntireBalance = action is Deposit && amount !is EarnAmount.Exact,
                minDeposit = { minDeposit.of(params.userWalletId, params.currency) },
            ).getOrElse { raise(GetFeeError.UnknownError) }
            val steps = transactions.build(preparation.batch, unpricedFee(params.currency)).getOrElse {
                raise(GetFeeError.UnknownError)
            }
            PricedBatch(
                userWallet = userWallet,
                batch = preparation.batch,
                levels = fees.levels(
                    userWallet = userWallet,
                    currency = params.currency,
                    steps = steps,
                    gasMargin = if (preparation.isFor(request)) BigInteger.ZERO else ESTIMATE_GAS_MARGIN,
                ).bind(),
            )
        }

    override suspend fun maxAmount(action: EarnFlowAction): Either<EarnSessionError, BigDecimal> = either {
        ensure(toggles.isGauntletVaultEnabled) { EarnSessionError.Failed() }
        refreshBeforeWithdrawal(action)
        val state = ensureNotNull(currentState()) { EarnSessionError.Failed() }
        // The product may have offered Withdraw before the refresh brought the lock: without this the fee never loads
        if (action is Withdraw) withdrawBlockOf(state, preparations.now())?.let { raise(it.toRejection()) }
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
        val selectedFee = ensureNotNull(fee.fee as? Fee.Ethereum) { EarnSessionError.Failed() }
        checks.validate(request, state, selectedFee).bind()
        val gaslessFee = fee.extended?.takeIf { it.isGasless && action.isGaslessAllowed }
        ensure(gaslessFee != null || selectedFee !is Fee.Ethereum.TokenCurrency) { EarnSessionError.Failed() }
        val userWallet = getUserWalletUseCase(params.userWalletId).getOrElse { raise(EarnSessionError.Failed()) }

        val preparation = preparations.reuseOrPrepare(userWallet = userWallet, state = state, request = request)
            .mapLeft(VaultTxError::toSessionError)
            .bind()
        plans.create(
            action = action,
            state = state,
            preparation = preparation,
            fee = selectedFee,
            feeType = fee.feeType,
            gaslessFee = gaslessFee,
        ).bind().also { plan -> checks.ensureWorthSending(plan).bind() }
    }

    override suspend fun verify(plan: EarnPlan): EarnVerification {
        val vaultPlan = plan as? VaultPlan ?: return EarnVerification.Rejected(EarnSessionError.Failed())
        return recheck(vaultPlan).fold(ifLeft = EarnVerification::Rejected, ifRight = { it })
    }

    override fun execute(plan: VerifiedPlan): Flow<EarnSigningStep> = flow {
        val vaultPlan = (plan as? VaultVerifiedPlan)?.plan?.takeIf { isNativeCoin }
        val userWallet = getUserWalletUseCase(params.userWalletId).getOrNull()
        if (vaultPlan == null || userWallet == null) {
            emit(EarnSigningStep.Failed(SendTransactionError.UnknownError()))
            return@flow
        }

        val tx = vaultPlan.txAnalytics(usdValuation, params.currency)
        emit(EarnSigningStep.AwaitingConfirmation(stepLabel = null, tx = tx))
        sender.send(userWallet = userWallet, network = params.currency.network, plan = vaultPlan).fold(
            ifLeft = { error -> emitSendFailure(plan = vaultPlan, tx = tx, error = error) },
            ifRight = { sent ->
                emitSent(plan = vaultPlan, tx = tx, sent = sent) {
                    sentResults.sentResult(params, vaultPlan, currentState())
                }
            },
        )
    }

    override fun track(ref: EarnTxRef): Flow<EarnTxStatus> = flow {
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
            context = sentResults.trackContext(state, sentWithdrawals[ref.id]),
        )
        val statuses = txTracking.track(target)
        emitAll(if (ref.id in finalResultHashes) statuses.map { it.copy(result = null) } else statuses)
    }

    override suspend fun screenAnalytics(action: EarnFlowAction): EarnScreenAnalytics {
        val state = currentState() ?: return EarnScreenAnalytics()
        return EarnScreenAnalytics(
            rate = state.market.displayedRate(),
            performanceFee = state.market.performanceFee,
            position = state.position.lastKnown()?.takeIf { it.isHeld }?.totalBalance,
        )
    }

    override suspend fun howItWorks(): EarnHowItWorks? = currentState()?.market?.let(::vaultHowItWorks)

    override suspend fun title(): TextReference? = currentState()?.let { VaultTexts.vaultTitle(it.vaultName) }

    private suspend fun recheck(plan: VaultPlan): Either<EarnSessionError, EarnVerification> = either {
        ensure(toggles.isGauntletVaultEnabled) { EarnSessionError.Failed() }
        val selectedFee = ensureNotNull(plan.fee as? Fee.Ethereum) { EarnSessionError.Failed() }
        val isUnwrap = plan.batch is VerifiedVaultBatch.Unwrap
        if (isUnwrap) refreshOwed().bind()
        val state = ensureNotNull(currentState()) { EarnSessionError.Failed() }
        val gaslessFee = plan.gaslessFee
        val gaslessBalance = gaslessFee?.let {
            ensureNotNull(gaslessFees.balanceOf(params.userWalletId, it)) { EarnSessionError.Failed() }
        }
        val request = checks.recheck(
            plan = plan,
            state = state,
            gaslessBalance = gaslessBalance,
            now = preparations.now(),
        )
            .bind()
        // Checked here, right before signing: the flow calls execute straight after verify, so execute does not recheck
        if (!isUnwrap && preparations.isQuoteValid(plan.preparedAt) && !plan.isGaslessQuoteShort) {
            if (!plan.isFeeBelowEstimate) return@either EarnVerification.Verified(VaultVerifiedPlan(plan))
            ensureFeeCanBeRepriced(plan)
            return@either EarnVerification.Changed(plan)
        }

        val userWallet = getUserWalletUseCase(params.userWalletId).getOrElse { raise(EarnSessionError.Failed()) }
        val fresh = preparations.prepareFresh(userWallet = userWallet, state = state, request = request)
            .mapLeft(VaultTxError::toSessionError)
            .bind()
        val newPlan = plans.create(
            action = plan.action,
            state = state,
            preparation = fresh,
            fee = selectedFee,
            feeType = plan.feeType,
            gaslessFee = gaslessFee,
        ).bind()
        checks.ensureWorthSending(newPlan).bind()
        if (newPlan.isFeeBelowEstimate) ensureFeeCanBeRepriced(newPlan)
        val isRepriced = isRepriced(old = plan, new = newPlan, networkId = params.currency.network.rawId)
        if (newPlan.isGaslessQuoteShort || isRepriced) {
            EarnVerification.Changed(newPlan)
        } else {
            EarnVerification.Verified(VaultVerifiedPlan(newPlan))
        }
    }

    /** The flow keeps a custom fee across its reload, so a plan rebuilt for it would come back here again */
    private fun Raise<EarnSessionError>.ensureFeeCanBeRepriced(plan: VaultPlan) {
        val required = ensureNotNull(plan.totalGasLimit) { EarnSessionError.Failed() }
        ensure(plan.feeType != AnalyticsParam.FeeType.Custom) {
            EarnSessionError.Rejected(VaultTexts.gasLimitTooLow(required))
        }
    }

    /** The owed figure is cached by the backend for minutes and shrinks as soon as the wallet unwraps elsewhere */
    private suspend fun refreshOwed(): Either<EarnSessionError, Unit> =
        vaultFetcher(VaultFetcher.Params(userWalletId = params.userWalletId, currency = params.currency))
            .mapLeft { error ->
                TangemLogger.e("Vault positions not refreshed before the unwrap", error)
                EarnSessionError.Failed(error)
            }

    private suspend fun FlowCollector<EarnSigningStep>.emitSendFailure(
        plan: VaultPlan,
        tx: EarnTxAnalytics,
        error: VaultSendError,
    ) {
        val batch = plan.batch
        val sentBeforeUnwrap = error.sentBeforeUnwrap(batch)
        if (batch is VerifiedVaultBatch.Withdrawal && sentBeforeUnwrap != null) {
            TangemLogger.e("Vault withdrawal sent, its unwrap failed or its outcome is unknown: $error")
            emitSent(plan = plan, tx = tx, sent = sentBeforeUnwrap, isFinalResult = true) {
                plan.unwrapPendingResult(batch, params.currency)
            }
            return
        }

        if (error.isSigned) analyticsEventHandler.sendTxSigned(vaultAnalytics(params), tx)
        if (error is VaultSendError.OutcomeUnknown) {
            // Confirming again could execute the batch twice: the flow closes and the positions show what went through
            TangemLogger.e("Vault batch ${batch.batchId} got no answer: ${error.error.getDescription()}")
            refreshPositions()
            emit(vaultOutcomeUnknown(batch.batchId))
            return
        }

        // Steps sent before the failed one changed the balance the next plan is built from
        val stepFailure = error as? VaultSendError.StepFailed
        if (stepFailure != null) refreshPositions()
        val lastSent = stepFailure?.lastSentBeforeMainStep(batch)
        if (stepFailure == null || lastSent == null) {
            val sendError = error.toSendTransactionError()
            // The UI error of a failed step is generic, the analytics keep the code the network gave
            analyticsEventHandler.sendTxSendFailed(vaultAnalytics(params), tx, stepFailure?.error ?: sendError)
            emit(EarnSigningStep.Failed(sendError))
            return
        }
        // No Sent: the backend registers nothing under these hashes for the background tracker to follow
        TangemLogger.e(
            "Vault ${stepFailure.failedStep} step failed after ${stepFailure.sent.size} sent: " +
                stepFailure.error.getDescription(),
        )
        analyticsEventHandler.sendTxSendFailed(vaultAnalytics(params), tx, stepFailure.error)
        emit(vaultPartlySent(batch.operation, lastSent.txHash))
    }

    /** Sent goes first: once the flow knows the hash, it never offers to send the plan again */
    private suspend fun FlowCollector<EarnSigningStep>.emitSent(
        plan: VaultPlan,
        tx: EarnTxAnalytics,
        sent: List<VaultSentTransaction>,
        isFinalResult: Boolean = false,
        result: suspend () -> EarnResult,
    ) {
        val hash = sent.firstOrNull { it.type in plan.batch.mainSteps }?.txHash
        if (hash == null) {
            TangemLogger.e("Vault batch sent without its main step")
            emit(EarnSigningStep.Failed(SendTransactionError.UnknownError()))
            return
        }

        val batch = plan.batch
        if (batch is VerifiedVaultBatch.Deposit) depositLocks.lockDeposit(batch, preparations.now(), hash)
        val ref = refOf(hash, tx)
        if (isFinalResult) finalResultHashes += hash
        plan.withdrawal?.let { sentWithdrawals[hash] = it }
        emit(EarnSigningStep.Sent(ref))
        analyticsEventHandler.sendTxSent(vaultAnalytics(params), tx)
        // No refresh here: the backend counts the operation only later, and the tracker refreshes once it settles
        emit(EarnSigningStep.Done(ref, result()))
    }

    private fun refOf(hash: String, tx: EarnTxAnalytics) = EarnTxRef(
        version = TX_REF_VERSION,
        productId = params.productId,
        id = hash,
        userWalletId = params.userWalletId,
        currencyId = params.currency.id,
        createdAt = preparations.now(),
        analytics = tx,
    )

    /**
     * The withdrawal flow reads the max once, as it opens: the cached position may be minutes old by then. Later reads
     * reuse what this refresh stored instead of bypassing the backend cache on every prepare
     */
    private suspend fun refreshBeforeWithdrawal(action: EarnFlowAction) {
        if (action is Withdraw) refreshPositions()
    }

    private suspend fun refreshPositions() {
        vaultFetcher(VaultFetcher.Params(userWalletId = params.userWalletId, currency = params.currency))
            .onLeft { TangemLogger.e("Vault positions refresh failed", it) }
    }

    private suspend fun currentState(): VaultMarketState? {
        if (!isNativeCoin) return null
        val key = params.vaultMarketKey() ?: return null
        val snapshot = withTimeoutOrNull(VAULT_TIMEOUT) {
            vaultSupplier(params.userWalletId).first { it != VaultSnapshot.Loading }
        }
        return snapshot?.markets?.get(key)
    }

    private class PricedBatch(val userWallet: UserWallet, val batch: VerifiedVaultBatch, val levels: TransactionFee)

    @AssistedFactory
    interface Factory : EarnSession.Factory {
        override fun create(params: EarnProduct.Params): VaultSession
    }

    private companion object {
        const val TX_REF_VERSION = 1
        val ESTIMATE_GAS_MARGIN: BigInteger = BigInteger.valueOf(1_000)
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
        new.isFeeBelowEstimate ||
        oldGas == null ||
        newGas == null ||
        newGas > oldGas ||
        new.withdrawMode != old.withdrawMode ||
        new.withdrawal?.period != old.withdrawal?.period ||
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

/** The steps sent when only the unwrap after the main step failed or got no answer */
private fun VaultSendError.sentBeforeUnwrap(batch: VerifiedVaultBatch): List<VaultSentTransaction>? {
    val sent = when (this) {
        is VaultSendError.StepFailed -> sent.takeIf { failedStep == EarnVaultStepType.UNWRAP }
        is VaultSendError.OutcomeUnknown -> sent
        else -> null
    }
    return sent?.takeIf { steps -> steps.any { it.type in batch.mainSteps } }
}

private fun VaultSendError.StepFailed.lastSentBeforeMainStep(batch: VerifiedVaultBatch): VaultSentTransaction? =
    sent.takeIf { steps -> steps.none { it.type in batch.mainSteps } }?.lastOrNull()

private suspend fun VaultPlan.txAnalytics(usdValuation: EarnUsdValuation, currency: CryptoCurrency): EarnTxAnalytics {
    val operation = when (batch) {
        is VerifiedVaultBatch.Deposit -> EarnTxOperation.Deposit
        is VerifiedVaultBatch.Withdrawal -> EarnTxOperation.Withdraw(isEntire = isEntireWithdrawal)
        // Wrapping and unwrapping are never events
        is VerifiedVaultBatch.Unwrap -> return EarnTxAnalytics()
    }
    return earnTxAnalytics(operation, usdValuation.bucket(currency, expectedAmount))
}

private val VerifiedVaultBatch.operation: VaultOperation
    get() = when (this) {
        is VerifiedVaultBatch.Deposit -> VaultOperation.Deposit
        is VerifiedVaultBatch.Withdrawal -> VaultOperation.Withdraw
        is VerifiedVaultBatch.Unwrap -> VaultOperation.Unwrap
    }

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

/**
 * The steps carry their own gas limits; the price comes with the level the user picks. EIP-1559, as a zero legacy gas
 * price is read as "derive it from the amount", which a zero amount cannot give
 */
private fun unpricedFee(currency: CryptoCurrency): Fee.Ethereum = Fee.Ethereum.EIP1559(
    amount = Amount(currencySymbol = currency.symbol, value = BigDecimal.ZERO, decimals = currency.decimals),
    gasLimit = BigInteger.ZERO,
    maxFeePerGas = BigInteger.ZERO,
    priorityFee = BigInteger.ZERO,
)