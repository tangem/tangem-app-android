package com.tangem.domain.jointaccount.safe

import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeInnerCall

/**
 * Translates a Yield Mode operation between the form the app speaks in and the calls the Safe runs, in order. Like
 * [JointTransferPayloadCodec], both directions are one contract: whatever [decode] reads, [encode] writes back byte
 * for byte.
 *
 * Only the form is checked here. Whether the module, the factory and the fee are the ones this account must use is
 * the verifier's business.
 */
interface JointYieldPayloadCodec {

    /** `null` when the intent cannot be encoded: an address out of shape, a fee or an amount out of range */
    fun encode(intent: JointYieldIntent): List<SafeInnerCall>?

    /** `null` for anything but the exact calls of one Yield Mode operation over one token and one module */
    fun decode(calls: List<SafeInnerCall>): JointYieldIntent?
}