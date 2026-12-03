package com.tangem.features.onramp.selecttoken

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

/** The Buy and Sell token lists open from the main screen action buttons, hence the "Main Screen" category. */
internal sealed class OnrampOperationAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Main Screen", event = event, params = params) {

    class BuyScreenOpened : OnrampOperationAnalyticsEvent(event = "Buy Screen Opened")

    class SellScreenOpened : OnrampOperationAnalyticsEvent(event = "Sell Screen Opened")

    data class BuyTokenClicked(val currencySymbol: String) : OnrampOperationAnalyticsEvent(
        event = "Buy Token Clicked",
        params = mapOf(AnalyticsParam.Key.TOKEN_PARAM to currencySymbol),
    )

    data class SellTokenClicked(val currencySymbol: String) : OnrampOperationAnalyticsEvent(
        event = "Sell Token Clicked",
        params = mapOf(AnalyticsParam.Key.TOKEN_PARAM to currencySymbol),
    )

    data class HotTokenClicked(val currencySymbol: String) : OnrampOperationAnalyticsEvent(
        event = "Hot Token Clicked",
        params = mapOf(AnalyticsParam.Key.TOKEN_PARAM to currencySymbol),
    )

    data class ButtonClose(val source: AnalyticsParam.ScreensSources) : OnrampOperationAnalyticsEvent(
        event = "Button - Close",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )
}