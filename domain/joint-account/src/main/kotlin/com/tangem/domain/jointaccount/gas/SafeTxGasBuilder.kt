package com.tangem.domain.jointaccount.gas

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import java.math.BigInteger

/**
 * Assembles the [SafeTx] around an inner call. Everything the backend validates against the chain
 * (nonce, deployment state, gas estimate, gas price) is read right before signing — a stale value
 * earns a `NONCE_MISMATCH` / `GAS_PRICE_TOO_LOW` / `GAS_PRICE_TOO_HIGH` and a second tap.
 */
class SafeTxGasBuilder(
    private val networkReader: JointNetworkReader,
    private val refundReceiverProvider: JointRefundReceiverProvider,
    private val batchGasEstimator: JointBatchGasEstimator,
    private val batchCodec: JointBatchPayloadCodec,
    private val yieldCodec: JointYieldPayloadCodec,
) {

    /**
     * @param isGasSimulated the gas of [call] is taken from the simulation instead of the node, as for a batch: a
     * Yield Mode call moves the position at the provider, and what it costs depends on the state the node does not
     * replay
     */
    suspend fun build(
        userWalletId: UserWalletId,
        network: Network,
        call: SafeInnerCall,
        gasToken: SafeGasToken,
        isGasSimulated: Boolean = false,
    ): Either<Throwable, SafeTx> = assemble(
        userWalletId = userWalletId,
        network = network,
        gasToken = gasToken,
        payload = Payload(call = call, operation = SafeTx.OPERATION_CALL) {
            if (isGasSimulated) {
                simulate(userWalletId = userWalletId, network = network, calls = listOf(call))
            } else {
                estimateCall(userWalletId = userWalletId, network = network, call = call)
            }
        },
    )

    /**
     * A batch is a delegate call of [multiSendCall], which a node cannot estimate as a call from the Safe, so
     * `safeTxGas` is the simulated sum over [innerCalls] — the calls [multiSendCall] packs, in the same order.
     */
    suspend fun buildBatch(
        userWalletId: UserWalletId,
        network: Network,
        multiSendCall: SafeInnerCall,
        innerCalls: List<SafeInnerCall>,
        gasToken: SafeGasToken,
    ): Either<Throwable, SafeTx> = assemble(
        userWalletId = userWalletId,
        network = network,
        gasToken = gasToken,
        payload = Payload(call = multiSendCall, operation = SafeTx.OPERATION_DELEGATE_CALL) {
            simulate(userWalletId = userWalletId, network = network, calls = innerCalls)
        },
    )

    /**
     * The form the creation path gives an operation: one call travels as it is, several as a `multiSend`.
     *
     * @param isGasSimulated as in [build]; several calls are always priced by the simulation
     */
    suspend fun buildCalls(
        userWalletId: UserWalletId,
        network: Network,
        calls: List<SafeInnerCall>,
        gasToken: SafeGasToken,
        isGasSimulated: Boolean = false,
    ): Either<Throwable, SafeTx> = either {
        ensure(calls.isNotEmpty()) { IllegalStateException("An operation carries at least one call") }

        val singleCall = calls.singleOrNull()
        if (singleCall != null) {
            build(
                userWalletId = userWalletId,
                network = network,
                call = singleCall,
                gasToken = gasToken,
                isGasSimulated = isGasSimulated,
            ).bind()
        } else {
            buildBatch(
                userWalletId = userWalletId,
                network = network,
                multiSendCall = pack(calls).bind(),
                innerCalls = calls,
                gasToken = gasToken,
            ).bind()
        }
    }

    /**
     * [gasToken] is held by the Yield Module at [moduleAddress], so the batch ends with a withdraw of the whole
     * refund: the Safe has it by the time it pays the executor. The refund is known only once the gas is, so the
     * gas is estimated over a withdraw of a token amount and the real one is written in afterwards.
     *
     * @param calls the calls of the operation itself, in order
     */
    suspend fun buildWithFeeWithdraw(
        userWalletId: UserWalletId,
        network: Network,
        calls: List<SafeInnerCall>,
        gasToken: SafeGasToken.Token,
        moduleAddress: String,
    ): Either<Throwable, SafeTx> = either {
        val draftCalls = calls + feeWithdrawCall(gasToken, moduleAddress, amountWei = ESTIMATED_WITHDRAW_AMOUNT).bind()
        val safeTx = buildBatch(
            userWalletId = userWalletId,
            network = network,
            multiSendCall = pack(draftCalls).bind(),
            innerCalls = draftCalls,
            gasToken = gasToken,
        ).bind()

        val finalCalls = calls + feeWithdrawCall(gasToken, moduleAddress, amountWei = safeTx.maxRefund).bind()
        safeTx.copy(data = pack(finalCalls).bind().data)
    }

    private fun feeWithdrawCall(
        gasToken: SafeGasToken.Token,
        moduleAddress: String,
        amountWei: BigInteger,
    ): Either<Throwable, SafeInnerCall> = either {
        val feeWithdraw = JointYieldIntent.Withdraw(
            tokenContract = gasToken.address,
            moduleAddress = moduleAddress,
            amountWei = amountWei,
        )

        ensureNotNull(yieldCodec.encode(feeWithdraw)?.singleOrNull()) {
            IllegalStateException("The withdraw of the fee cannot be encoded")
        }
    }

    private fun pack(calls: List<SafeInnerCall>): Either<Throwable, SafeInnerCall> = either {
        ensureNotNull(batchCodec.encode(calls)) {
            IllegalStateException("The batch cannot be encoded")
        }
    }

    private suspend fun assemble(
        userWalletId: UserWalletId,
        network: Network,
        gasToken: SafeGasToken,
        payload: Payload,
    ): Either<Throwable, SafeTx> = either {
        val refundReceiver = Either
            .catch { refundReceiverProvider.refundReceiver() }
            .bind()
            .lowercase()
        ensure(EVM_ADDRESS.matches(refundReceiver)) {
            IllegalStateException("The fee recipient is not an EVM address: $refundReceiver")
        }

        val code = networkReader.getCode(userWalletId = userWalletId, network = network).bind()
        val isDeployed = code.length > EMPTY_CODE.length

        val nonce = if (isDeployed) {
            networkReader.getContractNonce(userWalletId = userWalletId, network = network).bind()
        } else {
            BigInteger.ZERO
        }

        val estimate = payload.estimate().bind()

        val gasPrice = networkReader.getGasPrice(userWalletId = userWalletId, network = network).bind()
        val baseGas = baseGas(chainId = networkReader.getChainId(network = network).bind())

        SafeTx(
            to = payload.call.to,
            value = payload.call.value,
            data = payload.call.data,
            operation = payload.operation,
            safeTxGas = estimate.withSafeTxGasMargin(),
            baseGas = if (isDeployed) baseGas else baseGas + DEPLOY_GAS,
            gasPrice = gasToken.gasPriceInTokenCurrency(coinGasPrice = gasPrice.withGasPriceMargin()),
            gasToken = gasToken.address,
            refundReceiver = refundReceiver,
            nonce = nonce,
        )
    }

    private suspend fun estimateCall(
        userWalletId: UserWalletId,
        network: Network,
        call: SafeInnerCall,
    ): Either<Throwable, BigInteger> = networkReader.estimateGasLimit(
        userWalletId = userWalletId,
        network = network,
        to = call.to,
        value = call.value,
        data = call.data,
    )

    /**
     * The simulation is the only source: a node estimates every call on its own, so calls that depend on each
     * other get a wrong figure there. Without an answer nothing is built, and the estimator logs why it gave none.
     */
    private suspend fun simulate(
        userWalletId: UserWalletId,
        network: Network,
        calls: List<SafeInnerCall>,
    ): Either<Throwable, BigInteger> = either {
        ensure(calls.isNotEmpty()) { IllegalArgumentException("A batch without inner calls") }

        when (val estimate = batchGasEstimator.estimate(userWalletId, network, calls)) {
            is JointBatchGasEstimate.Estimated -> estimate.gas
            JointBatchGasEstimate.Reverted -> raise(IllegalStateException("The calls revert in the simulation"))
            JointBatchGasEstimate.Unavailable -> raise(IllegalStateException("The gas simulation is unavailable"))
        }
    }

    private class Payload(
        val call: SafeInnerCall,
        val operation: Int,
        val estimate: suspend () -> Either<Throwable, BigInteger>,
    )

    /** Rounded up, so an odd estimate never lands below the margin */
    private fun BigInteger.withSafeTxGasMargin(): BigInteger =
        withMargin(numerator = SAFE_TX_GAS_MARGIN_NUMERATOR, denominator = SAFE_TX_GAS_MARGIN_DENOMINATOR)

    private fun BigInteger.withGasPriceMargin(): BigInteger =
        withMargin(numerator = GAS_PRICE_MARGIN_NUMERATOR, denominator = GAS_PRICE_MARGIN_DENOMINATOR)

    private fun BigInteger.withMargin(numerator: BigInteger, denominator: BigInteger): BigInteger {
        val (quotient, remainder) = (this * numerator).divideAndRemainder(denominator)
        return if (remainder.signum() == 0) quotient else quotient + BigInteger.ONE
    }

    companion object {
        /**
         * What the Safe machinery itself burns per execution; validated by the backend as an exact match.
         * One shared value for native and token payloads.
         */
        val SAFE_BASE_GAS: BigInteger = BigInteger.valueOf(110_000)

        private const val OPTIMISM_CHAIN_ID = 10L
        private const val BASE_CHAIN_ID = 8453L

        /**
         * Networks whose `baseGas` differs from [SAFE_BASE_GAS], by chain id. Executing in these costs the executor
         * more than the gas of the execution accounts for, and with the shared value the refund falls short of what
         * the executor paid.
         */
        private val BASE_GAS_BY_CHAIN_ID: Map<Long, BigInteger> = mapOf(
            OPTIMISM_CHAIN_ID to BigInteger.valueOf(210_000),
            BASE_CHAIN_ID to BigInteger.valueOf(210_000),
        )

        /** Added to `baseGas` when the first operation in the network also deploys the Safe */
        val DEPLOY_GAS: BigInteger = BigInteger.valueOf(300_000)

        /** `address(0)`: the refund is paid in the network's coin */
        const val NATIVE_GAS_TOKEN = "0x0000000000000000000000000000000000000000"

        /** +50 % over the estimate: the inner call must not run out of gas mid-execution */
        private val SAFE_TX_GAS_MARGIN_NUMERATOR = BigInteger.valueOf(3)
        private val SAFE_TX_GAS_MARGIN_DENOMINATOR = BigInteger.valueOf(2)

        /**
         * +100 % over the network estimate, by requirement. The backend re-estimates the price itself when the
         * operation arrives and refuses a value outside its corridor around that estimate, so a price that moved
         * far enough between the two readings is answered with `GAS_PRICE_TOO_LOW` / `GAS_PRICE_TOO_HIGH` and the
         * operation is rebuilt on a fresh reading.
         */
        private val GAS_PRICE_MARGIN_NUMERATOR = BigInteger.valueOf(2)
        private val GAS_PRICE_MARGIN_DENOMINATOR = BigInteger.ONE

        /** The amount the gas of the withdraw is estimated with: the one the personal Smart Gas flow uses */
        private val ESTIMATED_WITHDRAW_AMOUNT = BigInteger.valueOf(10_000)

        private const val EMPTY_CODE = "0x"
        private val EVM_ADDRESS = Regex(pattern = "^0x[0-9a-f]{40}$")

        /** `baseGas` of an operation in the network of [chainId], the deployment of the Safe not included */
        fun baseGas(chainId: Long): BigInteger = BASE_GAS_BY_CHAIN_ID[chainId] ?: SAFE_BASE_GAS
    }
}