package com.tangem.tap.domain.walletregistration

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.TrackingContextExcludedEvent

/**
 * Backend-authentication analytics events (category "Backend Auth").
 */
internal sealed class BackendAuthAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Backend Auth", event = event, params = params) {

    class UnexpectedWalletCurve(cardId: String) : BackendAuthAnalyticsEvent(
        event = "Unexpected Wallet Curve",
        params = mapOf("Card Id" to cardId),
    )

    /**
     * Wallet binding never surfaces to the user, and failures that don't reach the server are invisible
     * on the backend — so this event is the only production signal of how often binding fails.
     */
    open class WalletLinked(source: Source, cardParams: Map<String, String> = emptyMap()) : BackendAuthAnalyticsEvent(
        event = "Wallet Linked",
        params = mapOf("Source" to source.value) + cardParams,
    )

    /** Carries the params of a card that isn't the selected wallet, so the selected wallet's ones must not override them */
    class CardWalletLinked(source: Source, cardParams: Map<String, String>) :
        WalletLinked(source, cardParams),
        TrackingContextExcludedEvent

    open class WalletRegistrationFailed(
        walletType: WalletType,
        stage: Stage,
        reason: String,
        source: Source,
        cardParams: Map<String, String> = emptyMap(),
    ) : BackendAuthAnalyticsEvent(
        event = "Wallet Registration Failed",
        params = mapOf(
            "Wallet Type" to walletType.value,
            "Stage" to stage.value,
            "Reason" to reason,
            "Source" to source.value,
        ) + cardParams,
    ) {

        /** See [CardWalletLinked] */
        class CardWalletRegistrationFailed(
            stage: Stage,
            reason: String,
            source: Source,
            cardParams: Map<String, String>,
        ) : WalletRegistrationFailed(
            walletType = WalletType.Cold,
            stage = stage,
            reason = reason,
            source = source,
            cardParams = cardParams,
        ),
            TrackingContextExcludedEvent

        enum class WalletType(val value: String) {
            Mobile("Mobile"),
            Cold("Cold"),
        }

        enum class Stage(val value: String) {
            Register("Register"),
            Nonce("Nonce"),
            Prepare("Prepare"),
            Submit("Submit"),
        }
    }

    /** The user scenario that started the registration */
    enum class Source(val value: String) {
        Scan("Scan"),
        CreateWallet("Create Wallet"),
        ImportWallet("Import Wallet"),
        Upgrade("Upgrade"),
        Backup("Backup"),
        Derivation("Derivation"),
        Sign("Sign"),
        AppLaunch("App Launch"),
        Unlock("Unlock"),
    }
}