package com.tangem.features.commonfeatures.impl.managefunds.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.commonfeatures.api.managefunds.ExternalManageFundsAnalyticsEvents
import com.tangem.features.commonfeatures.api.managefunds.ExternalManageFundsAnalyticsEvents.AddFundsButton
import com.tangem.features.commonfeatures.api.managefunds.ExternalManageFundsAnalyticsEvents.TransferButton
import javax.inject.Inject

internal class DefaultExternalManageFundsAnalyticsEvents @Inject constructor() : ExternalManageFundsAnalyticsEvents {

    override fun addFundsScreenOpened(source: AnalyticsParam.ScreensSources): AnalyticsEvent =
        ManageFundsAnalyticsEvent.MethodScreenOpened(source)

    override fun addFundsButtonClicked(button: AddFundsButton): AnalyticsEvent = when (button) {
        AddFundsButton.Buy -> ManageFundsAnalyticsEvent.ButtonBuy()
        AddFundsButton.Swap -> ManageFundsAnalyticsEvent.ButtonSwap()
        AddFundsButton.Receive -> ManageFundsAnalyticsEvent.ButtonReceive()
    }

    override fun transferScreenOpened(source: AnalyticsParam.ScreensSources): AnalyticsEvent =
        TransferAnalyticsEvent.MethodScreenOpened(source)

    override fun transferButtonClicked(button: TransferButton): AnalyticsEvent = when (button) {
        TransferButton.Send -> TransferAnalyticsEvent.ButtonSend()
        TransferButton.Swap -> TransferAnalyticsEvent.ButtonSwap()
        TransferButton.SwapAndSend -> TransferAnalyticsEvent.ButtonSwapAndSend()
        TransferButton.Sell -> TransferAnalyticsEvent.ButtonSell()
    }
}