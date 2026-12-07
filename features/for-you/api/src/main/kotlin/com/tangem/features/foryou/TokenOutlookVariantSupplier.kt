package com.tangem.features.foryou

/**
 * Answers which version of the token outlook the user sees. Consumers ask this supplier and never read the remote
 * toggle or the Amplitude experiment themselves.
 */
interface TokenOutlookVariantSupplier {

    /**
     * `true` when the remote toggle is on and the value [awaitAssignment] got for the selected wallet is the treatment
     * group: the outlook shows the price block. A getter, so the answer follows the toggle and the selected wallet.
     */
    val isVariantB: Boolean

    /**
     * Waits a bounded time for the selected wallet's experiment assignment (and tracks its exposure) when the remote
     * toggle is on; returns at once when it is off. Until a wallet's first await returns, [isVariantB] is `false` for
     * it; the device cache is never read, as it may hold another user's variant.
     */
    suspend fun awaitAssignment()
}