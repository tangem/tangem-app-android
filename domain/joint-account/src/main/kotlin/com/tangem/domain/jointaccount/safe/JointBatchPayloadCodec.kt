package com.tangem.domain.jointaccount.safe

import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx

/**
 * Translates a batch between the calls the app speaks in and the single `multiSend` payload the Safe executes as a
 * delegate call of `MultiSendCallOnly`. Like [JointTransferPayloadCodec], both directions are one contract: the

 */
interface JointBatchPayloadCodec {

    /** The `multiSend` call that runs [calls] in order; `null` when they cannot be packed, an empty list included */
    fun encode(calls: List<SafeInnerCall>): SafeInnerCall?

    /**
     * The calls [safeTx] carries, in order. `null` unless it is a delegate call of [MULTI_SEND_CALL_ONLY] without
     * value whose calldata is exactly one batch of plain calls.
     */
    fun decode(safeTx: SafeTx): List<SafeInnerCall>?

    companion object {
        /** `MultiSendCallOnly` v1.5.0, deployed at the same address in every supported network */
        const val MULTI_SEND_CALL_ONLY = "0xa83c336b20401af773b6219ba5027174338d1836"
    }
}