package com.tangem.feature.wallet.child.organizetokens.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

sealed class PortfolioOrganizeTokensAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent("Portfolio / Organize Tokens", event, params) {

    sealed class OrganizeSortType(val value: String) {
        data object ByBalance : OrganizeSortType("By Balance")
        data object Manually : OrganizeSortType("Manually")
    }

    class ScreenOpened : PortfolioOrganizeTokensAnalyticsEvent("Organize Tokens Screen Opened")

    class ByBalance : PortfolioOrganizeTokensAnalyticsEvent("Button - By Balance")

    class Group : PortfolioOrganizeTokensAnalyticsEvent("Button - Group")

    class Apply(
        isGrouped: Boolean,
        organizeSortType: OrganizeSortType,
    ) : PortfolioOrganizeTokensAnalyticsEvent(
        "Button - Apply",
        params = mapOf(
            "Group" to if (isGrouped) "On" else "Off",
            "Sort" to organizeSortType.value,
        ),
    )

    class Cancel : PortfolioOrganizeTokensAnalyticsEvent("Button - Cancel")
}