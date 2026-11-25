package com.tangem.data.jointaccount.safe

import com.tangem.blockchain.blockchains.ethereum.multisend.MultiSendCallData
import com.tangem.blockchain.extensions.formatHex
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec.Companion.MULTI_SEND_CALL_ONLY
import java.math.BigInteger
import javax.inject.Inject

/** The packing is the blockchain SDK's [MultiSendCallData] in both directions */
internal class DefaultJointBatchPayloadCodec @Inject constructor() : JointBatchPayloadCodec {

    /** `null` for what the SDK refuses to pack ([IllegalArgumentException]): a target, value or calldata out of shape */
    override fun encode(calls: List<SafeInnerCall>): SafeInnerCall? {
        if (calls.isEmpty()) return null

        return try {
            val multiSend = MultiSendCallData(
                calls = calls.map { call ->
                    MultiSendCallData.Call(to = call.to, value = call.value, data = call.data)
                },
            )
            SafeInnerCall(
                to = MULTI_SEND_CALL_ONLY,
                value = BigInteger.ZERO,
                data = multiSend.dataHex.formatHex().lowercase(),
            )
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    override fun decode(safeTx: SafeTx): List<SafeInnerCall>? {
        if (safeTx.operation != SafeTx.OPERATION_DELEGATE_CALL) return null
        if (!safeTx.to.equals(MULTI_SEND_CALL_ONLY, ignoreCase = true)) return null
        if (safeTx.value != BigInteger.ZERO) return null

        return MultiSendCallData.decode(rawData = safeTx.data)?.calls?.map { call ->
            SafeInnerCall(to = call.to, value = call.value, data = call.data)
        }
    }
}