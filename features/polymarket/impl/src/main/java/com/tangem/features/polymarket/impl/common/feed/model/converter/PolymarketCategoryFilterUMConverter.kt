package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

internal object PolymarketCategoryFilterUMConverter {

    fun convert(
        filters: List<PolymarketCategoryFilter>,
        selected: PolymarketCategoryFilter?,
        onSelect: (PolymarketCategoryFilter) -> Unit,
    ): ImmutableList<TangemTabItemUM.Content> = filters.mapNotNull { filter ->
        val label = filter.label() ?: return@mapNotNull null
        TangemTabItemUM.Content(
            id = filter.value,
            label = label,
            isSelected = filter == selected,
            onClick = { onSelect(filter) },
        )
    }.toImmutableList()

    private fun PolymarketCategoryFilter.label(): TextReference? = when (this) {
        PolymarketCategoryFilter.Games -> resourceReference(R.string.prediction_filter_games)
        PolymarketCategoryFilter.Props -> resourceReference(R.string.prediction_filter_questions)
        PolymarketCategoryFilter.CryptoPeriod.FiveMinutes -> resourceReference(R.string.prediction_filter_5m)
        PolymarketCategoryFilter.CryptoPeriod.FifteenMinutes -> resourceReference(R.string.prediction_filter_15m)
        PolymarketCategoryFilter.CryptoPeriod.OneHour -> resourceReference(R.string.prediction_filter_1h)
        PolymarketCategoryFilter.CryptoPeriod.FourHours -> resourceReference(R.string.prediction_filter_4h)
        PolymarketCategoryFilter.CryptoPeriod.Daily -> resourceReference(R.string.prediction_filter_daily)
        PolymarketCategoryFilter.CryptoPeriod.Today -> resourceReference(R.string.common_today)
        PolymarketCategoryFilter.CryptoPeriod.Future -> resourceReference(R.string.prediction_filter_future)
        is PolymarketCategoryFilter.Unknown -> null
    }
}