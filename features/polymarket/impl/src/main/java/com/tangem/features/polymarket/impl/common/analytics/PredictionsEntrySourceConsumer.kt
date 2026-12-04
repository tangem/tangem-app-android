package com.tangem.features.polymarket.impl.common.analytics

/**
 * One-shot source for a session opened by a predictions deeplink; consumed by the first screen the user sees
 * (Welcome or Main) so subsequent screens in the same session do not carry `Source = Deeplink`.
 */
internal interface PredictionsEntrySourceConsumer {

    fun consume(): PredictionsAnalytics.EntrySource?

    companion object {
        val None: PredictionsEntrySourceConsumer = object : PredictionsEntrySourceConsumer {
            override fun consume(): PredictionsAnalytics.EntrySource? = null
        }
    }
}