package com.tangem.feature.wallet.child.organizetokens.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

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
        grouping: AnalyticsParam.OnOffState,
        organizeSortType: OrganizeSortType,
    ) : PortfolioOrganizeTokensAnalyticsEvent(
        "Button - Apply",
        params = mapOf(
            "Group" to grouping.value,
            "Sort" to organizeSortType.value,
        ),
    )

    class Cancel : PortfolioOrganizeTokensAnalyticsEvent("Button - Cancel")
}