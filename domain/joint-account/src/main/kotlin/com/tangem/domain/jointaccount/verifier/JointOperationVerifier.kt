package com.tangem.domain.jointaccount.verifier

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.jointaccount.model.JointOperationSignError.VerificationFailed
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.jointaccount.safe.JointTransferPayloadCodec
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.safe.SafeAddressCalculator
import com.tangem.domain.jointaccount.signing.JointSignatureRecoverer
import java.math.BigInteger

/**
 * The local checks a co-signer runs before anything reaches the card — each blocks the signature on its own:
 *
 * 1. the Safe address resolves from the composition the app knows (CREATE2, the Safe singleton);
 * 2. this wallet's own owner address is among the members;
 * 3. the `SafeTx` decodes to exactly what the UI shows the user — recipient, amount, asset, or the Yield Mode
 * operation with its module, factory and fee;
 * 4. the payload has one of the shapes allowed for the operation's mode and never targets the Safe itself;
 * 5. the refund fields pay what the operation was built to pay, and no one else;
 * 6. every `approve` vote the backend relays, the initiator's own included, recovers to the member it names.
 */
class JointOperationVerifier(
    private val payloadCodec: JointTransferPayloadCodec,
    private val batchCodec: JointBatchPayloadCodec,
    private val yieldCodec: JointYieldPayloadCodec,
    private val safeAddressCalculator: SafeAddressCalculator,
    private val signatureRecoverer: JointSignatureRecoverer,
) {

    /**
     * What the refund fields are allowed to say, read from the same sources the creation path used.
     *
     * @param refundReceiver the fee recipient `SafeTxGasBuilder` puts into an operation it creates
     * @param networkGasPrice the current gas price of the network in the coin, the reference the ceiling is taken
     * from; `null` leaves the ceiling unchecked
     * @param gasToken the operation's gas token as the creation path prices it
     */
    data class RefundBounds(
        val refundReceiver: String,
        val networkGasPrice: BigInteger?,
        val gasToken: SafeGasToken,
    )

    /**
     * What a Yield Mode operation is allowed to point at. The payload names its own module and factory, so matching
     * the screen is not enough: both are compared to the ones this Safe must use.
     *
     * @param moduleAddress the Yield Module the factory assigns to the Safe
     * @param factoryAddress the factory that deploys modules in the network
     * @param maxNetworkFee the highest fee the module may be allowed to charge, in the token's smallest units;
     * `null` leaves the ceiling unchecked
     */
    data class YieldBounds(
        val moduleAddress: String,
        val factoryAddress: String,
        val maxNetworkFee: BigInteger?,
    )

    /** @param yieldBounds required for a Yield Mode operation, which is refused without them */
    fun verify(
        jointAccount: JointAccount,
        operation: JointOperation,
        displayed: JointOperationIntent,
        ownerAddress: String,
        refundBounds: RefundBounds,
        yieldBounds: YieldBounds? = null,
    ): Either<JointOperationSignError, Unit> = either {
        // Nothing the mode allows is longer: an oversized payload fails before anything touches it
        ensure(operation.safeTx.data.length <= displayed.maxCalldataLength()) {
            VerificationFailed(reason = VerificationFailed.Reason.FORBIDDEN_FORM)
        }
        val safeAddress = ensureNotNull(jointAccount.safeAddress) {
            VerificationFailed(reason = VerificationFailed.Reason.SAFE_ADDRESS_MISMATCH)
        }

        checkSafeAddress(jointAccount = jointAccount, safeAddress = safeAddress)
        checkMembership(ownerAddress = ownerAddress, jointAccount = jointAccount)
        val feeWithdraw = displayed.feeWithdraw
        if (feeWithdraw != null) {
            checkFeeWithdraw(safeTx = operation.safeTx, feeWithdraw = feeWithdraw, bounds = yieldBounds)
        }
        when (displayed) {
            is JointOperationIntent.Transfer -> if (feeWithdraw == null) {
                checkTransfer(safeTx = operation.safeTx, displayed = displayed.transfer, safeAddress = safeAddress)
            } else {
                checkCarriedCalls(
                    safeTx = operation.safeTx,
                    ownCalls = payloadCodec.encode(displayed.transfer)?.let { call -> listOf(call) },
                    feeWithdraw = feeWithdraw,
                    safeAddress = safeAddress,
                )
            }
            is JointOperationIntent.Yield -> checkYield(
                safeTx = operation.safeTx,
                displayed = displayed.yield,
                feeWithdraw = feeWithdraw,
                safeAddress = safeAddress,
                bounds = yieldBounds,
            )
        }
        checkRefund(safeTx = operation.safeTx, chainId = operation.chainId, bounds = refundBounds)
        checkVotes(jointAccount = jointAccount, operation = operation, safeAddress = safeAddress)
    }

    private fun Raise<JointOperationSignError>.checkTransfer(
        safeTx: SafeTx,
        displayed: JointTransferIntent,
        safeAddress: String,
    ) {
        checkDisplayedPayload(safeTx = safeTx, displayed = displayed)
        checkForm(safeTx = safeTx, safeAddress = safeAddress)
    }

    private fun JointOperationIntent.maxCalldataLength(): Int = when (this) {
        is JointOperationIntent.Transfer -> {
            if (feeWithdraw == null) TRANSFER_CALLDATA_LENGTH else TRANSFER_WITH_FEE_WITHDRAW_CALLDATA_LENGTH
        }
        is JointOperationIntent.Yield -> {
            if (feeWithdraw == null) YIELD_CALLDATA_LENGTH else YIELD_WITH_FEE_WITHDRAW_CALLDATA_LENGTH
        }
    }

    private fun Raise<JointOperationSignError>.checkYield(
        safeTx: SafeTx,
        displayed: JointYieldIntent,
        feeWithdraw: JointYieldIntent.Withdraw?,
        safeAddress: String,
        bounds: YieldBounds?,
    ) {
        val forbiddenForm = VerificationFailed(reason = VerificationFailed.Reason.FORBIDDEN_FORM)

        ensureNotNull(bounds) { forbiddenForm }
        // A withdraw is only the tail of another operation
        ensure(displayed !is JointYieldIntent.Withdraw) { forbiddenForm }
        checkYieldBounds(displayed = displayed, safeAddress = safeAddress, bounds = bounds)

        checkCarriedCalls(
            safeTx = safeTx,
            ownCalls = yieldCodec.encode(displayed),
            feeWithdraw = feeWithdraw,
            safeAddress = safeAddress,
        )
    }

    /**
     * The withdraw is not on the screen, so nothing but these bounds stands between a co-signer and a call that
     * moves the position: the module is the account's own, the token is the one the refund is paid in, and the
     * amount is no more than that refund.
     */
    private fun Raise<JointOperationSignError>.checkFeeWithdraw(
        safeTx: SafeTx,
        feeWithdraw: JointYieldIntent.Withdraw,
        bounds: YieldBounds?,
    ) {
        ensureNotNull(bounds) { VerificationFailed(reason = VerificationFailed.Reason.FORBIDDEN_FORM) }
        ensure(feeWithdraw.moduleAddress.equals(bounds.moduleAddress, ignoreCase = true)) {
            VerificationFailed(reason = VerificationFailed.Reason.YIELD_MODULE_MISMATCH)
        }

        val isRefundCovered = normalized(feeWithdraw.tokenContract) == normalized(safeTx.gasToken) &&
            normalized(safeTx.gasToken) != ZERO_ADDRESS &&
            feeWithdraw.amountWei.signum() > 0 &&
            feeWithdraw.amountWei <= safeTx.maxRefund
        ensure(isRefundCovered) { VerificationFailed(reason = VerificationFailed.Reason.REFUND_MISMATCH) }
    }

    /** @param ownCalls the calls of the operation itself; the withdraw of the fee follows them */
    private fun Raise<JointOperationSignError>.checkCarriedCalls(
        safeTx: SafeTx,
        ownCalls: List<SafeInnerCall>?,
        feeWithdraw: JointYieldIntent.Withdraw?,
        safeAddress: String,
    ) {
        val forbiddenForm = VerificationFailed(reason = VerificationFailed.Reason.FORBIDDEN_FORM)

        val carriedCalls = ensureNotNull(readCalls(safeTx)) { forbiddenForm }
        ensure(carriedCalls.none { call -> call.to.equals(safeAddress, ignoreCase = true) }) { forbiddenForm }

        val feeWithdrawCalls = if (feeWithdraw == null) emptyList() else yieldCodec.encode(feeWithdraw)
        val expected = if (ownCalls == null || feeWithdrawCalls == null) null else pack(ownCalls + feeWithdrawCalls)
        val isMatching = expected != null &&
            safeTx.operation == expected.operation &&
            safeTx.to.equals(expected.call.to, ignoreCase = true) &&
            safeTx.value == expected.call.value &&
            normalized(safeTx.data) == normalized(expected.call.data)

        ensure(isMatching) { VerificationFailed(reason = VerificationFailed.Reason.PAYLOAD_MISMATCH) }
    }

    /**
     * Matching the screen proves nothing here: an operation built by another member shows whatever module, factory
     * and fee it carries. A foreign module would receive the unlimited approval, a foreign factory would deploy a
     * module no one controls, and the fee is what the module may take from the position on every top-up.
     */
    private fun Raise<JointOperationSignError>.checkYieldBounds(
        displayed: JointYieldIntent,
        safeAddress: String,
        bounds: YieldBounds,
    ) {
        ensure(displayed.moduleAddress.equals(bounds.moduleAddress, ignoreCase = true)) {
            VerificationFailed(reason = VerificationFailed.Reason.YIELD_MODULE_MISMATCH)
        }
        if (displayed !is JointYieldIntent.Enable) return

        val activation = displayed.activation
        if (activation is JointYieldIntent.Activation.Deploy) {
            val isOwnDeployment = activation.factoryAddress.equals(bounds.factoryAddress, ignoreCase = true) &&
                activation.ownerAddress.equals(safeAddress, ignoreCase = true)
            ensure(isOwnDeployment) {
                VerificationFailed(reason = VerificationFailed.Reason.YIELD_DEPLOYMENT_MISMATCH)
            }
        }

        val isFeeAllowed = displayed.maxNetworkFee.signum() > 0 &&
            (bounds.maxNetworkFee == null || displayed.maxNetworkFee <= bounds.maxNetworkFee)
        ensure(isFeeAllowed) { VerificationFailed(reason = VerificationFailed.Reason.YIELD_FEE_OUT_OF_RANGE) }
    }

    /** `null` for anything but a plain call or a delegate call of `MultiSendCallOnly` carrying one batch */
    private fun readCalls(safeTx: SafeTx): List<SafeInnerCall>? = when (safeTx.operation) {
        SafeTx.OPERATION_CALL -> listOf(SafeInnerCall(to = safeTx.to, value = safeTx.value, data = safeTx.data))
        SafeTx.OPERATION_DELEGATE_CALL -> batchCodec.decode(safeTx)
        else -> null
    }

    /** One call travels as itself, several as one batch — the rule `JointOperationYieldResolver` reads back */
    private fun pack(calls: List<SafeInnerCall>): PackedCalls? {
        val singleCall = calls.singleOrNull()
        if (singleCall != null) return PackedCalls(call = singleCall, operation = SafeTx.OPERATION_CALL)

        return batchCodec.encode(calls)?.let { batch ->
            PackedCalls(call = batch, operation = SafeTx.OPERATION_DELEGATE_CALL)
        }
    }

    private class PackedCalls(val call: SafeInnerCall, val operation: Int)

    /**
     * The relayer executes with the very signatures relayed here, so one that does not recover to its member means
     * a signature set other than the one on screen would execute. The initiator signs by creating the operation and
     * is shown as approving, so their vote must be among them. A `reject` carries none and is not checked.
     */
    private fun Raise<JointOperationSignError>.checkVotes(
        jointAccount: JointAccount,
        operation: JointOperation,
        safeAddress: String,
    ) {
        val voteMismatch = VerificationFailed(reason = VerificationFailed.Reason.VOTE_SIGNATURE_MISMATCH)
        val approvals = operation.signatures.filter { it.state == JointOperation.MemberSignature.State.SIGNED }

        operation.initiator?.let { initiator ->
            ensure(approvals.any { it.address.equals(initiator, ignoreCase = true) }) { voteMismatch }
        }
        approvals
            .forEach { vote ->
                val signature = ensureNotNull(vote.signature) { voteMismatch }
                val isMember = jointAccount.members.any { it.address.equals(vote.address, ignoreCase = true) }
                ensure(isMember) { voteMismatch }

                val signer = signatureRecoverer
                    .recoverSafeTxSigner(
                        safeTx = operation.safeTx,
                        chainId = operation.chainId,
                        safeAddress = safeAddress,
                        signature = signature,
                    )
                    .getOrNull()
                ensure(signer != null && signer.equals(vote.address, ignoreCase = true)) { voteMismatch }
            }
    }

    /**
     * The Safe pays the refund out of its own balance, so a co-signer who ignores these fields signs away funds
     * beyond the transfer on screen. Each field is compared to what the creation path would have put there: the gas
     * token it was priced in, our fee recipient, and one of the two known `baseGas` values. `gasPrice` is only

     * moment.
     *
     * Two of the fields mean something to the contract that a range check alone would miss. `refundReceiver` of
     * the zero address is not a recipient but an instruction to pay `tx.origin`, so whoever executes the
     * operation is paid — refused outright, because the fee recipient we compare against is only checked for
     * being an address and could itself be zero by misconfiguration. A negative `gasPrice` is no uint256 at all
     * and would otherwise pass the ceiling and fail later as a generic signing error instead of a refund
     * mismatch. Zero is left alone deliberately: `execTransaction` pays nothing when `gasPrice` is zero.
     */
    private fun Raise<JointOperationSignError>.checkRefund(safeTx: SafeTx, chainId: Long, bounds: RefundBounds) {
        val refundMismatch = VerificationFailed(reason = VerificationFailed.Reason.REFUND_MISMATCH)

        // Spelled the same way the digest normalizes them: a receiver without the 0x prefix is still an address
        val refundReceiver = normalized(safeTx.refundReceiver)
        ensure(normalized(safeTx.gasToken) == normalized(bounds.gasToken.address)) { refundMismatch }
        ensure(refundReceiver != ZERO_ADDRESS) { refundMismatch }
        ensure(refundReceiver == normalized(bounds.refundReceiver)) { refundMismatch }
        ensure(safeTx.baseGas in allowedBaseGas(chainId)) { refundMismatch }
        ensure(safeTx.gasPrice.signum() >= 0) { refundMismatch }
        val networkGasPrice = bounds.networkGasPrice ?: return
        // Scaled before the conversion: rounding a sub-unit token price up first would multiply the rounding too
        val gasPriceCeiling = bounds.gasToken.gasPriceInTokenCurrency(
            coinGasPrice = networkGasPrice * GAS_PRICE_CEILING_MULTIPLIER,
        )
        ensure(safeTx.gasPrice <= gasPriceCeiling) { refundMismatch }
    }

    private fun Raise<JointOperationSignError>.checkSafeAddress(jointAccount: JointAccount, safeAddress: String) {
        val owners = jointAccount.members.map(JointAccount.Member::address)

        val isMatching = safeAddressCalculator.compute(owners = owners, threshold = jointAccount.threshold)
            .getOrNull()
            ?.equals(safeAddress, ignoreCase = true) == true

        ensure(isMatching) {
            VerificationFailed(reason = VerificationFailed.Reason.SAFE_ADDRESS_MISMATCH)
        }
    }

    private fun Raise<JointOperationSignError>.checkMembership(ownerAddress: String, jointAccount: JointAccount) {
        val isMember = jointAccount.members.any { member ->
            member.address.equals(ownerAddress, ignoreCase = true)
        }

        ensure(isMember) { VerificationFailed(reason = VerificationFailed.Reason.NOT_A_MEMBER) }
    }

    /**

     * to what the operation actually carries. Re-encoding rather than decoding is deliberate: it is the payload
     * bytes that get signed, so they are what must match.
     */
    private fun Raise<JointOperationSignError>.checkDisplayedPayload(safeTx: SafeTx, displayed: JointTransferIntent) {
        val expected = payloadCodec.encode(displayed)

        val isMatching = expected != null &&
            safeTx.to.equals(expected.to, ignoreCase = true) &&
            safeTx.value == expected.value &&
            normalized(safeTx.data) == normalized(expected.data)

        ensure(isMatching) { VerificationFailed(reason = VerificationFailed.Reason.PAYLOAD_MISMATCH) }
    }

    private fun Raise<JointOperationSignError>.checkForm(safeTx: SafeTx, safeAddress: String) {
        ensure(!safeTx.to.equals(safeAddress, ignoreCase = true)) {
            VerificationFailed(reason = VerificationFailed.Reason.FORBIDDEN_FORM)
        }
        ensure(safeTx.operation == SafeTx.OPERATION_CALL) {
            VerificationFailed(reason = VerificationFailed.Reason.FORBIDDEN_FORM)
        }

        // The two allowed shapes are exactly the ones the codec can read back
        ensure(payloadCodec.decode(safeTx) != null) {
            VerificationFailed(reason = VerificationFailed.Reason.FORBIDDEN_FORM)
        }
    }

    private fun normalized(data: String): String = "0x" + data.lowercase().removePrefix(prefix = "0x")

    private companion object {
        // "0x" + transfer(address,uint256) selector + two 32-byte ABI words — nothing allowed is longer
        const val TRANSFER_CALLDATA_LENGTH = 2 + 8 + 64 + 64

        /**
         * A batch of the transfer and the withdraw of the fee: "0x", the `multiSend` selector, the offset and
         * length words, and the two packed calls (85 bytes of header and 68 bytes of calldata each) padded to
         * whole words.
         */
        const val TRANSFER_WITH_FEE_WITHDRAW_CALLDATA_LENGTH = 2 + 8 + 64 + 64 + 320 * 2

        /**
         * The longest Yield Mode payload is the batch of the deployment and the approval: "0x", the `multiSend`
         * selector, the offset and length words, and the two packed calls (85 bytes of header each, 100 and 68
         * bytes of calldata) padded to whole words.
         */
        const val YIELD_CALLDATA_LENGTH = 2 + 8 + 64 + 64 + 352 * 2

        /** The same batch with the withdraw of the fee as the third call: 85 more bytes of header and 68 of calldata */
        const val YIELD_WITH_FEE_WITHDRAW_CALLDATA_LENGTH = 2 + 8 + 64 + 64 + 512 * 2

        /**
         * Creation prices `gasPrice` at ×2 of the network price. An operation collecting signatures for hours
         * carries the price of the moment it was built, so the ceiling leaves room for the network price to halve
         * meanwhile; anything above it is refused.
         */
        val GAS_PRICE_CEILING_MULTIPLIER: BigInteger = BigInteger.valueOf(4)

        /** `refundReceiver` of this value is not a recipient but an instruction to pay `tx.origin` */
        const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"

        /**
         * The values `SafeTxGasBuilder` can put there: with and without the Safe deployment. The shared value stays

         * only refunds the executor less, which costs the members nothing.
         */
        fun allowedBaseGas(chainId: Long): Set<BigInteger> {
            return setOf(SafeTxGasBuilder.SAFE_BASE_GAS, SafeTxGasBuilder.baseGas(chainId))
                .flatMap { baseGas -> listOf(baseGas, baseGas + SafeTxGasBuilder.DEPLOY_GAS) }
                .toSet()
        }
    }
}