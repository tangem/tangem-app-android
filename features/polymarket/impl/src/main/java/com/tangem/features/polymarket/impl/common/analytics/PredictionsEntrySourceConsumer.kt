package com.tangem.features.polymarket.impl.common.analytics

/**
 * One-shot source for the first screen the user sees (Welcome or Main) in a Predictions session,
 * so subsequent screens (e.g. reconnect inside Predictions) fall back to [PredictionsAnalytics.EntrySource.Other].
 */
internal interface PredictionsEntrySourceConsumer {

    fun consume(): PredictionsAnalytics.EntrySource

    fun setNext(source: PredictionsAnalytics.EntrySource)

    companion object {
        val None: PredictionsEntrySourceConsumer = object : PredictionsEntrySourceConsumer {
            override fun consume(): PredictionsAnalytics.EntrySource = PredictionsAnalytics.EntrySource.Other

            override fun setNext(source: PredictionsAnalytics.EntrySource) = Unit
        }
    }
}