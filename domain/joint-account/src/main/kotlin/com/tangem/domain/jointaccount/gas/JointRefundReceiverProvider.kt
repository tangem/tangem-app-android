package com.tangem.domain.jointaccount.gas

/**
 * The address the Safe refunds the relayer to: the treasury the backend names. The backend refuses an operation
 * naming any other, and the gasless service's fee recipient is a different address.
 */
interface JointRefundReceiverProvider {

    /** Throws when the backend does not answer and no address is remembered: there is no address to fall back to */
    suspend fun refundReceiver(): String

    /** Forgets the remembered address, so the next [refundReceiver] asks the backend again */
    suspend fun invalidate()
}