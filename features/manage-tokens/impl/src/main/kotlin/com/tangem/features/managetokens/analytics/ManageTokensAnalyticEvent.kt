package com.tangem.features.managetokens.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.OtelIncludedEvent
import com.tangem.core.analytics.models.OtelMetric
import com.tangem.features.managetokens.component.ManageTokensSource
import com.tangem.features.managetokens.utils.list.ChangedCurrencies

internal sealed class ManageTokensAnalyticEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(
    category = "Manage Tokens",
    event = event,
    params = params,
) {

    class ScreenOpened(source: ManageTokensSource) : ManageTokensAnalyticEvent(
        event = "Manage Tokens Screen Opened",
        params = mapOf(AnalyticsParam.Key.SOURCE to source.analyticsName),
    )

    class TokensIsNotFound(query: String, source: ManageTokensSource) : ManageTokensAnalyticEvent(
        event = "Token Is Not Found",
        params = mapOf(
            INPUT to query,
            AnalyticsParam.Key.SOURCE to source.analyticsName,
        ),
    )

    class TokenSwitcherChanged(
        tokenSymbol: String,
        isSelected: Boolean,
        source: ManageTokensSource,
    ) : ManageTokensAnalyticEvent(
        event = "Token Switcher Changed",
        params = mapOf(
            AnalyticsParam.Key.TOKEN_PARAM to tokenSymbol,
            AnalyticsParam.Key.STATE to AnalyticsParam.OnOffState.from(isSelected),
            AnalyticsParam.Key.SOURCE to source.analyticsName,
        ),
    )

    class TokenAdded(
        currenciesToAdd: ChangedCurrencies,
        source: ManageTokensSource,
    ) : ManageTokensAnalyticEvent(
        event = "Token Added",
        params = mapOf(
            COUNT to currenciesToAdd.values.sumOf { it.size }.toString(),
            AnalyticsParam.Key.TOKEN_PARAM to currenciesToAdd.toAnalyticsValue(),
            AnalyticsParam.Key.SOURCE to source.analyticsName,
        ),
    ), OtelIncludedEvent {

        // Source lets monitoring single out additions from Markets
        override val otelMetric = OtelMetric.Counter(allowedParams = setOf(AnalyticsParam.Key.SOURCE))
    }
    class ButtonLater : ManageTokensAnalyticEvent(
        event = "Button - Later",
        params = mapOf(AnalyticsParam.SOURCE to ManageTokensSource.ONBOARDING.analyticsName),
    )
}

private fun ChangedCurrencies.toAnalyticsValue(): String = entries.joinToString(separator = ", ") { (token, networks) ->
    networks.joinToString(separator = ", ") { network -> "${token.symbol}(${network.name})" }
}

private const val INPUT = "Input"
private const val COUNT = "Count"