package com.tangem.tap.common.pushes

import android.os.Bundle
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.tap.common.analytics.events.Push
import javax.inject.Inject

internal class PushOpenedAnalyticsSender @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    fun sendIfOpenedByPush(extras: Bundle?) {
        if (extras?.containsKey(PushNotificationDelegate.OPENED_FROM_GCM_PUSH) != true) return

        val payload = PayloadToDeeplinkConverter.bundleToPayload(extras)
        if (PayloadToDeeplinkConverter.isOpenReportedByTangemPayHandler(payload)) return

        analyticsEventHandler.send(Push.PushNotificationOpened())
    }
}