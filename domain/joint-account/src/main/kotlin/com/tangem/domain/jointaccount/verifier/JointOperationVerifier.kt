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
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.safe.JointTransferPayloadCodec
import com.tangem.domain.jointaccount.safe.SafeAddressCalculator
import com.tangem.domain.jointaccount.signing.JointSignatureRecoverer
import java.math.BigInteger

/**
 * The local checks a co-signer runs before anything reaches the card — each blocks the signature on its own:
 *
 * 1. the Safe address resolves from the composition the app knows (CREATE2, the Safe singleton);
 * 2. this wallet's own owner address is among the members;
 * 3. the `SafeTx` decodes to exactly what the UI shows the user — recipient, amount, asset;
 * 4. the payload has one of the shapes allowed for the operation's mode and never targets the Safe itself;
 * 5. the refund fields pay what the operation was built to pay, and no one else;
 * 6. every `approve` vote the backend relays, the initiator's own included, recovers to the member it names.
 */
class JointOperationVerifier(
    private val payloadCodec: JointTransferPayloadCodec,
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

    fun verify(
        jointAccount: JointAccount,
        operation: JointOperation,
        displayed: JointOperationIntent,
        ownerAddress: String,
        refundBounds: RefundBounds,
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
        when (displayed) {
            is JointOperationIntent.Transfer -> checkTransfer(
                safeTx = operation.safeTx,
                displayed = displayed.transfer,
                safeAddress = safeAddress,
            )
            is JointOperationIntent.Yield -> raise(
                VerificationFailed(reason = VerificationFailed.Reason.FORBIDDEN_FORM),
            )
        }
        checkRefund(safeTx = operation.safeTx, bounds = refundBounds)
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
        is JointOperationIntent.Transfer -> TRANSFER_CALLDATA_LENGTH
        // Not signable until its checks exist, whatever the payload is
        is JointOperationIntent.Yield -> 0
    }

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
    private fun Raise<JointOperationSignError>.checkRefund(safeTx: SafeTx, bounds: RefundBounds) {
        val refundMismatch = VerificationFailed(reason = VerificationFailed.Reason.REFUND_MISMATCH)

        // Spelled the same way the digest normalizes them: a receiver without the 0x prefix is still an address
        val refundReceiver = normalized(safeTx.refundReceiver)
        ensure(normalized(safeTx.gasToken) == normalized(bounds.gasToken.address)) { refundMismatch }
        ensure(refundReceiver != ZERO_ADDRESS) { refundMismatch }
        ensure(refundReceiver == normalized(bounds.refundReceiver)) { refundMismatch }
        ensure(safeTx.baseGas in ALLOWED_BASE_GAS) { refundMismatch }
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

        /** The two values `SafeTxGasBuilder` can put there: with and without the Safe deployment */
        val ALLOWED_BASE_GAS = setOf(
            SafeTxGasBuilder.SAFE_BASE_GAS,
            SafeTxGasBuilder.SAFE_BASE_GAS + SafeTxGasBuilder.DEPLOY_GAS,
        )

        /**
         * Creation prices `gasPrice` at ×2 of the network price. An operation collecting signatures for hours
         * carries the price of the moment it was built, so the ceiling leaves room for the network price to halve
         * meanwhile; anything above it is refused.
         */
        val GAS_PRICE_CEILING_MULTIPLIER: BigInteger = BigInteger.valueOf(4)

        /** `refundReceiver` of this value is not a recipient but an instruction to pay `tx.origin` */
        const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"
    }
}