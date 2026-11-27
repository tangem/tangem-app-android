package com.tangem.domain.express

import com.tangem.domain.models.wallet.UserWallet

/**
 * Reports the hash of a sent exchange transaction to Express (`exchange-sent`).
 *
 * Until Express learns the hash, it keeps the exchange in `waiting-tx-hash`, so a report that failed for a reason
 * that can pass (no network, server error) is kept and delivered again by [sendPending].
 */
interface ExpressExchangeSentRepository {

    /**
     * Stores the report, then sends it. Throws the failure of this attempt. A failure Express did not answer with
     * its own error keeps the report stored and retries it in the background.
     */
    @Suppress("LongParameterList")
    suspend fun send(
        userWallet: UserWallet,
        txId: String,
        fromNetwork: String,
        fromAddress: String,
        payInAddress: String,
        txHash: String,
        payInExtraId: String?,
    )

    /** Sends each stored report once more. Never throws. */
    suspend fun sendPending()
}