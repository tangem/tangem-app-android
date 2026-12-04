package com.tangem.feature.swap.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam.Key.PROVIDER
import com.tangem.core.analytics.models.AnalyticsParam.Key.RECEIVE_BLOCKCHAIN
import com.tangem.core.analytics.models.AnalyticsParam.Key.RECEIVE_TOKEN
import com.tangem.core.analytics.models.AnalyticsParam.Key.SEND_BLOCKCHAIN
import com.tangem.core.analytics.models.AnalyticsParam.Key.SEND_TOKEN
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import java.math.BigDecimal

/** Packs' own "Send" tap, sent when the swap runs a Packs account top-up or withdrawal. */
internal class CollectiblesSendAnalyticsEvent private constructor(
    direction: String,
    amount: BigDecimal?,
    providerName: String?,
    sendCurrency: CryptoCurrency,
    receiveCurrency: CryptoCurrency?,
) : AnalyticsEvent(
    category = "Collectibles Account Main Screen",
    event = "Button - Send",
    params = buildMap {
        put("Direction", direction)
        put("Receive Method", "Wallet")
        amount?.let { put("Amount", it.stripTrailingZeros().toPlainString()) }
        put(SEND_TOKEN, sendCurrency.symbol)
        put(SEND_BLOCKCHAIN, sendCurrency.network.name)
        receiveCurrency?.let { currency ->
            put(RECEIVE_TOKEN, currency.symbol)
            put(RECEIVE_BLOCKCHAIN, currency.network.name)
        }
        providerName?.let { put(PROVIDER, it) }
    },
) {

    companion object {

        /** `null` outside the Packs flows. [providerName] is `null` for a plain transfer, which has no provider. */
        fun createOrNull(
            accountFlow: AccountFlow?,
            sendCurrency: CryptoCurrency?,
            receiveCurrency: CryptoCurrency?,
            amount: BigDecimal?,
            providerName: String?,
        ): CollectiblesSendAnalyticsEvent? {
            val direction = when (accountFlow) {
                AccountFlow.CollectiblesTopUp -> "Funds"
                AccountFlow.CollectiblesWithdraw -> "Withdraw"
                else -> return null
            }
            sendCurrency ?: return null

            return CollectiblesSendAnalyticsEvent(
                direction = direction,
                amount = amount,
                providerName = providerName,
                sendCurrency = sendCurrency,
                receiveCurrency = receiveCurrency,
            )
        }
    }
}