package com.tangem.domain.jointaccount.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.jointaccount.safe.JointTransferPayloadCodec
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import java.math.BigInteger

/**
 * Turns what [CreateJointOperationUseCase] is asked to create into the calls the Safe runs, refusing a form it must
 * not sign
 */
class JointOperationPayloadFactory(
    private val payloadCodec: JointTransferPayloadCodec,
    private val batchCodec: JointBatchPayloadCodec,
    private val yieldCodec: JointYieldPayloadCodec,
) {

    /** Only the two known transfer shapes exist, and the Safe never calls itself */
    fun transfer(
        intent: JointTransferIntent,
        safeAddress: String,
        feeModuleAddress: String?,
    ): Either<JointOperationCreateError, JointOperationPayload> {
        if (!intent.isWellFormed()) return JointOperationCreateError.InvalidPayload.left()
        val call = payloadCodec.encode(intent) ?: return JointOperationCreateError.InvalidPayload.left()

        return singleCall(call = call, safeAddress = safeAddress, feeModuleAddress = feeModuleAddress)
    }

    private fun JointTransferIntent.isWellFormed(): Boolean {
        val isAmountValid = amountWei > BigInteger.ZERO && amountWei.bitLength() <= UINT256_BITS
        val isTokenValid = this !is JointTransferIntent.Erc20 || ADDRESS_FORMAT.matches(tokenContract)

        return isAmountValid && isTokenValid && ADDRESS_FORMAT.matches(recipient)
    }

    private fun singleCall(
        call: SafeInnerCall,
        safeAddress: String,
        feeModuleAddress: String?,
    ): Either<JointOperationCreateError, JointOperationPayload> {
        return if (call.to.equals(safeAddress, ignoreCase = true)) {
            JointOperationCreateError.InvalidPayload.left()
        } else {
            JointOperationPayload(call = call, feeModuleAddress = feeModuleAddress).right()
        }
    }

    fun batch(
        calls: List<SafeInnerCall>,
        safeAddress: String,
    ): Either<JointOperationCreateError, JointOperationPayload> {
        return createBatchCall(calls = calls, safeAddress = safeAddress).map { call ->
            JointOperationPayload(call = call, innerCalls = calls)
        }
    }

    private fun createBatchCall(
        calls: List<SafeInnerCall>,
        safeAddress: String,
    ): Either<JointOperationCreateError, SafeInnerCall> {
        if (calls.any { call -> call.to.equals(safeAddress, ignoreCase = true) }) {
            return JointOperationCreateError.InvalidPayload.left()
        }

        return batchCodec.encode(calls)?.right() ?: JointOperationCreateError.InvalidPayload.left()
    }

    /**
     * One call travels as it is, several as a `multiSend`: neither the verifier nor the backend takes a batch of one
     */
    fun yield(
        intent: JointYieldIntent,
        safeAddress: String,
        feeModuleAddress: String?,
    ): Either<JointOperationCreateError, JointOperationPayload> {
        // A withdraw is only the tail of another operation
        if (intent is JointYieldIntent.Withdraw) return JointOperationCreateError.InvalidPayload.left()

        val deployment = (intent as? JointYieldIntent.Enable)?.activation as? JointYieldIntent.Activation.Deploy
        if (deployment != null && !deployment.ownerAddress.equals(safeAddress, ignoreCase = true)) {
            return JointOperationCreateError.InvalidPayload.left()
        }

        val calls = yieldCodec.encode(intent) ?: return JointOperationCreateError.InvalidPayload.left()
        val singleCall = calls.singleOrNull()
            ?: return createBatchCall(calls = calls, safeAddress = safeAddress).map { call ->
                JointOperationPayload(call = call, innerCalls = calls, feeModuleAddress = feeModuleAddress)
            }

        return singleCall(call = singleCall, safeAddress = safeAddress, feeModuleAddress = feeModuleAddress)
            .map { payload -> payload.copy(isGasSimulated = true) }
    }

    private companion object {
        const val UINT256_BITS = 256
        val ADDRESS_FORMAT = Regex(pattern = "^0x[0-9a-fA-F]{40}$")
    }
}

/**
 * @property call what the operation carries on its own: a single call, or the `multiSend` of [innerCalls]
 * @property innerCalls the calls [call] packs when it is a `multiSend`; empty for a single call
 * @property feeModuleAddress the Yield Module the fee is withdrawn from; the withdraw is appended when the
 * `SafeTx` is built, so [call] does not carry it
 * @property isGasSimulated the gas of a single [call] comes from the simulation, as it always does for a batch
 */
data class JointOperationPayload(
    val call: SafeInnerCall,
    val innerCalls: List<SafeInnerCall> = emptyList(),
    val feeModuleAddress: String? = null,
    val isGasSimulated: Boolean = false,
)