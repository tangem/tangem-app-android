package com.tangem.feature.wallet.link

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletLinkError

internal sealed class WalletLinkAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Backend Auth", event = event, params = params) {

    class SheetShown : WalletLinkAnalyticsEvent(event = "Link Wallet Sheet Shown")

    class ButtonLinkWallet : WalletLinkAnalyticsEvent(event = "Button - Link Wallet")

    class Canceled : WalletLinkAnalyticsEvent(event = "Link Wallet Canceled")

    class WalletLinked(source: Source) : WalletLinkAnalyticsEvent(
        event = "Wallet Linked",
        params = mapOf("Source" to source.value),
    )

    class WalletRegistrationFailed(
        userWallet: UserWallet,
        error: WalletLinkError.Failed,
        source: Source,
    ) : WalletLinkAnalyticsEvent(
        event = "Wallet Registration Failed",
        params = mapOf(
            "Wallet Type" to when (userWallet) {
                is UserWallet.Cold -> "Cold"
                is UserWallet.Hot -> "Mobile"
            },
            "Stage" to error.stage.name,
            "Reason" to error.reason,
            "Source" to source.value,
        ),
    )

    enum class Source(val value: String) {
        Banner("Banner"),
        BottomSheet("Bottom Sheet"),
    }
}