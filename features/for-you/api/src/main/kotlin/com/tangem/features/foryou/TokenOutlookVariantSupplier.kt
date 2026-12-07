package com.tangem.features.foryou

/**
 * Answers which version of the token outlook the user sees. Consumers ask this supplier and never read the remote
 * toggle or the Amplitude experiment themselves.
 */
interface TokenOutlookVariantSupplier {

    /**
     * `true` when the remote toggle is on and the experiment value awaited by [awaitAssignment] is the treatment group:
     * the outlook shows the price block. A getter, so the answer follows the toggle at runtime.
     */
    val isVariantB: Boolean

    /**
     * Waits a bounded time for the experiment assignment to arrive (and tracks its exposure) when the remote toggle
     * is on; returns at once when it is off. Until it returns [isVariantB] is `false`; the device cache is never read,
     * as it may hold another user's variant.
     */
    suspend fun awaitAssignment()
}