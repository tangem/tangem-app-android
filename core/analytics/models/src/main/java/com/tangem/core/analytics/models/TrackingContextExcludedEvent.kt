package com.tangem.core.analytics.models

/**
 * An event a wallet context interceptor must not enrich with the selected wallet's params, e.g. one sent after its
 * wallet stops being the selected one, so the context would describe another wallet.
 */
sealed interface WalletContextExclusion {

    /** Lets an event decide per instance; excluded by default. */
    val isTrackingContextExcluded: Boolean
        get() = true
}

/** Skipped by the card context only. */
interface CardContextExcluded : WalletContextExclusion

/** Skipped by the mobile wallet context only. */
interface MobileContextExcluded : WalletContextExclusion

/** Skipped by every wallet context. */
interface TrackingContextExcludedEvent : CardContextExcluded, MobileContextExcluded