package com.tangem.features.tangempay.withdraw.bank.preview.completion

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.OfframpRecipientCheckFinished
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckResult
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckScreen
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckWaitBand
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.utils.time.CurrentTimeProvider
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

internal class RecipientCheckAnalyticsSender @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val currentTimeProvider: CurrentTimeProvider,
) {

    fun send(
        orderId: String,
        orderCreatedAtMillis: Long,
        rail: BankRail,
        result: RecipientCheckResult,
        shownOn: RecipientCheckScreen,
    ) {
        val wait = (currentTimeProvider.nowMillis() - orderCreatedAtMillis).milliseconds
        analyticsEventHandler.send(
            OfframpRecipientCheckFinished(
                orderId = orderId,
                rail = rail,
                result = result,
                shownOn = shownOn,
                waitBand = RecipientCheckWaitBand.of(wait),
            ),
        )
    }
}