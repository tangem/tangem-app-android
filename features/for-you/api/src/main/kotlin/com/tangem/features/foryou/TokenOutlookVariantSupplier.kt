package com.tangem.features.foryou

/**
 * Answers which version of the token outlook the user sees. Consumers ask this supplier and never read the feature
 * toggle or the Amplitude experiment themselves.
 */
interface TokenOutlookVariantSupplier {

    /**
     * `true` when the feature toggle is on and the selected wallet is in the treatment group: the outlook shows the
     * price block. Reads the variant already on the device without waiting, tracking an exposure when it is assigned.
     * While the toggle is off the experiment is not read at all.
     */
    fun isVariantB(): Boolean
}