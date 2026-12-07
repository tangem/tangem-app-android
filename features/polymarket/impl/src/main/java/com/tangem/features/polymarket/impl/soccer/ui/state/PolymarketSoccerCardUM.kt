package com.tangem.features.polymarket.impl.soccer.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetUM
import com.tangem.features.polymarket.impl.common.ui.counter.PolymarketCounter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
internal data class PolymarketSoccerCardUM(
    val id: String,
    val title: TextReference,
    val iconUrl: String?,
    val volume: TextReference,
    val rules: Rules?,
    val content: Content,
    val bets: ImmutableList<PolymarketBetUM> = persistentListOf(),
) {
    @Immutable
    data class Rules(val title: TextReference, val description: String)

    @Immutable
    sealed interface Content {
        data class Buttons(val outcomes: ImmutableList<Outcome>) : Content
        data class Rows(val outcomes: ImmutableList<Outcome>) : Content
        data class Picker(
            val items: ImmutableList<PolymarketCounter.Item>,
            val selectedId: String,
            val outcomes: ImmutableList<Outcome>,
        ) : Content
    }

    @Immutable
    data class Outcome(
        val target: Target,
        val title: TextReference,
        val price: TextReference,
        val appearance: PolymarketOutcomeAccent,
        val hasPrediction: Boolean = false,
    )

    /** The owning event is how the order flow reloads a market it was not handed; a child event cannot be read. */
    @Immutable
    data class Target(val eventId: String, val marketId: String, val assetId: String)
}