package com.tangem.features.polymarket.impl.onboarding

/**
 * Which bottom sheet the entry gate is showing. Not serializable for the reason given on
 * [com.tangem.features.polymarket.impl.entry.PolymarketEntryBottomSheetConfig].
 */
internal sealed interface PolymarketOnboardingBottomSheetConfig {

    /** Asks which wallet to go on with, on the Welcome shown before any wallet is chosen. */
    data object WalletChoice : PolymarketOnboardingBottomSheetConfig
}