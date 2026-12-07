package com.tangem.features.foryou

/**
 * Answers which version of the token outlook the user sees. Consumers ask this supplier and never read the feature
 * toggle or the Amplitude experiment themselves.
 */
interface TokenOutlookVariantSupplier {

    /**
     * `true` when the feature toggle is on and the value [awaitAssignment] got for the selected wallet is the treatment
     * group: the outlook shows the price block. A getter, so the answer follows the toggle and the selected wallet.
     */
    val isVariantB: Boolean

    /**
     * Waits a few seconds for the selected wallet's Amplitude variants and stores its assignment (reading it tracks an
     * exposure). Returns at once while the feature toggle is off. With no wallet selected, when the variants don't
     * arrive in time, or when another wallet gets selected meanwhile, nothing is stored and [isVariantB] stays `false`.
     * Only the last stored assignment is kept, so after a wallet switch [isVariantB] is `false` until the next await for
     * that wallet.
     */
    suspend fun awaitAssignment()
}