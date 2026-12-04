package com.tangem.features.commonfeatures.api.managefunds

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

/**
 * Add funds and Transfer events for screens that show their own copy of the [ManageFundsComponent] sheet instead of
 * the component itself.
 */
interface ExternalManageFundsAnalyticsEvents {

    fun addFundsScreenOpened(source: AnalyticsParam.ScreensSources): AnalyticsEvent

    fun addFundsButtonClicked(button: AddFundsButton): AnalyticsEvent

    fun transferScreenOpened(source: AnalyticsParam.ScreensSources): AnalyticsEvent

    fun transferButtonClicked(button: TransferButton): AnalyticsEvent

    enum class AddFundsButton { Buy, Swap, Receive }

    enum class TransferButton { Send, Swap, SwapAndSend, Sell }
}