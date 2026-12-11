package com.tangem.features.polymarket.impl.details.model.chart

import androidx.annotation.MainThread
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.features.polymarket.impl.common.midpoint
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketHistoryToken
import com.tangem.domain.polymarket.usecase.GetPolymarketPriceHistoryUseCase
import com.tangem.features.polymarket.impl.common.ui.chart.PolymarketProbabilityChart.Point
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import kotlin.time.Duration.Companion.minutes

@MainThread
internal class PolymarketEventChartController(
    private val scope: CoroutineScope,
    private val getHistory: GetPolymarketPriceHistoryUseCase,
    private val currentTimeProvider: CurrentTimeProvider,
) {
    val state: StateFlow<PolymarketEventChartSession.Snapshot?>
        field = MutableStateFlow(null)

    private var session: PolymarketEventChartSession? = null
    private var source: Source? = null
    private var isResumed = false
    private var runningRequest: PolymarketEventChartSession.Request? = null
    private val loadJob = JobHolder()

    fun onResume() {
        isResumed = true
        session?.reload(currentTimeProvider.nowMillis())
        publishAndLoad()
    }

    fun onPause() {
        isResumed = false
        cancelLoading()
        state.value = session?.state?.value
    }

    fun update(
        event: PolymarketEvent,
        quotes: Map<String, PolymarketLiveQuote> = emptyMap(),
        isRestUpdate: Boolean = true,
    ) {
        val now = currentTimeProvider.nowMillis()
        update(
            source = Source.Event(
                value = event,
                quotes = filterLiveQuotes(quotes, event.isLive && event.isEnded != true, now),
                restTimestampMillis = resolveRestTimestamp(
                    eventId = event.id,
                    dataFetchedAt = event.dataFetchedAt,
                    isRestUpdate = isRestUpdate,
                    nowMillis = now,
                ),
            ),
            retryFailed = isRestUpdate,
        )
    }

    fun updateSoccer(
        event: PolymarketSoccerEvent,
        quotes: Map<String, PolymarketLiveQuote>,
        isRestUpdate: Boolean = true,
    ) {
        val now = currentTimeProvider.nowMillis()
        update(
            source = Source.Soccer(
                value = event,
                quotes = filterLiveQuotes(quotes, event.isLive && event.isEnded != true, now),
                restTimestampMillis = resolveRestTimestamp(
                    eventId = event.id,
                    dataFetchedAt = event.dataFetchedAt,
                    isRestUpdate = isRestUpdate,
                    nowMillis = now,
                ),
            ),
            retryFailed = isRestUpdate,
        )
    }

    private fun resolveRestTimestamp(
        eventId: String,
        dataFetchedAt: Instant?,
        isRestUpdate: Boolean,
        nowMillis: Long,
    ): Long? = dataFetchedAt?.toEpochMilli()
        ?: if (isRestUpdate) nowMillis else source?.takeIf { it.eventId == eventId }?.restTimestampMillis

    private fun filterLiveQuotes(
        quotes: Map<String, PolymarketLiveQuote>,
        isLive: Boolean,
        nowMillis: Long,
    ): Map<String, PolymarketLiveQuote> {
        if (!isLive || quotes.isEmpty()) return emptyMap()
        val latestTimestamp = nowMillis + PolymarketEventChartSession.CLOCK_SKEW_TOLERANCE_MILLIS
        return quotes.filterValues { quote ->
            quote.midpoint() != null && quote.updatedAtMillis?.let { it in 1..latestTimestamp } == true
        }
    }

    private fun update(source: Source, retryFailed: Boolean = true) {
        val now = currentTimeProvider.nowMillis()
        val previous = session?.state?.value?.content
        val content = when (source) {
            is Source.Event -> PolymarketChartContent.create(
                event = source.value,
                nowMillis = now,
                previous = previous,
                quotes = source.quotes,
            )
            is Source.Soccer -> PolymarketSoccerChartContent.create(source.value, source.quotes, now)
        } ?: return clear()
        this.source = source
        if (previous?.eventId != content.eventId) {
            cancelLoading()
            session = PolymarketEventChartSession(content).apply { reload(now) }
        } else {
            session?.refresh(
                content,
                now,
                quoteTimestampsMillis = content.outcomes.associate { it.key to source.timestamp(it.key.assetId) },
            )
            if (retryFailed && session?.state?.value?.hasFailure == true) session?.reload(now)
        }
        if (!isResumed) cancelLoading()
        publishAndLoad()
    }

    private fun clear() {
        cancelLoading()
        session = null
        source = null
        state.value = null
    }

    fun onRefreshFailed() {
        val current = session ?: return
        current.refresh(
            current.state.value.content,
            currentTimeProvider.nowMillis(),
            quoteTimestampsMillis = emptyMap(),
        )
        publishAndLoad()
    }

    fun selectPeriod(id: String) {
        if (!isResumed) return
        val period = PolymarketChartPeriod.entries.firstOrNull { it.id == id } ?: return
        session?.selectPeriod(period, currentTimeProvider.nowMillis())
        publishAndLoad()
    }

    private fun cancelLoading() {
        loadJob.cancel()
        runningRequest = null
        session?.cancelLoading(currentTimeProvider.nowMillis())
    }

    private fun publishAndLoad() {
        val current = session ?: return
        val snapshot = current.state.value
        state.value = snapshot
        val request = snapshot.request
        if (request == null) {
            loadJob.cancel()
            runningRequest = null
            return
        }
        val loadedSource = source ?: return
        if (!isResumed || request === runningRequest) return
        loadJob.cancel()
        runningRequest = request
        val query = request.period.interval.historyQuery(
            lifetime = snapshot.content.lifetime,
            now = Instant.ofEpochMilli(currentTimeProvider.nowMillis()),
        )
        scope.launch {
            val tokens = request.outcomes.associate { outcome ->
                val key = outcome.key
                PolymarketHistoryToken(key.marketId, key.assetId, key.version) to key
            }
            val results = when (loadedSource) {
                is Source.Event -> getHistory(loadedSource.value, tokens.keys, query)
                is Source.Soccer -> getHistory.getSoccerHistory(loadedSource.value, tokens.keys, query)
            }
            ensureActive()
            val history = PolymarketChartHistory(
                points = results.mapNotNull { (token, result) ->
                    result.getOrNull()?.let { points ->
                        tokens.getValue(token) to points.map { Point(it.timestampMillis, it.probability.toDouble()) }
                            .toImmutableList()
                    }
                }.toMap().toImmutableMap(),
                fidelity = query.fidelityMinutes.minutes,
            )
            current.apply(request, history, currentTimeProvider.nowMillis())
            if (session === current) state.value = current.state.value
        }.saveIn(loadJob)
    }

    private sealed interface Source {
        val eventId: String
        val isEnded: Boolean
        val quotes: Map<String, PolymarketLiveQuote>
        val restTimestampMillis: Long?

        data class Event(
            val value: PolymarketEvent,
            override val quotes: Map<String, PolymarketLiveQuote>,
            override val restTimestampMillis: Long?,
        ) : Source {
            override val eventId: String get() = value.id
            override val isEnded: Boolean get() = value.isEnded == true
        }

        data class Soccer(
            val value: PolymarketSoccerEvent,
            override val quotes: Map<String, PolymarketLiveQuote>,
            override val restTimestampMillis: Long?,
        ) : Source {
            override val eventId: String get() = value.id
            override val isEnded: Boolean get() = value.isEnded == true
        }

        fun timestamp(assetId: String): Long? = if (isEnded) {
            null
        } else {
            quotes[assetId]?.updatedAtMillis ?: restTimestampMillis
        }
    }
}