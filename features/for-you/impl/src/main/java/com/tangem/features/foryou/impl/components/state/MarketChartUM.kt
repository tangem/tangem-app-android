package com.tangem.features.foryou.impl.components.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.foryou.impl.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
internal sealed class MarketChartUM(
    open val donutChart: DonutChartUM,
    open val aiInsight: AiInsightUM,
) {
    /**
     * @property assetCount number of assets the chart breaks down, for the "Top N assets" header. Not
     * derivable from [donutChart]'s slice count: the producer may close the ring with a grey "Other"
     * slice, which stands for the collapsed remainder rather than for one asset.
     */
    data class Loaded(
        override val donutChart: DonutChartUM.Loaded,
        val assetCount: Int,
        override val aiInsight: AiInsightUM = AiInsightUM.Hide,
        val topHoldingPercent: TextReference,
    ) : MarketChartUM(
        donutChart = donutChart,
        aiInsight = aiInsight,
    )

    data class NoData(
        val title: TextReference,
        private val donutText: TextReference,
    ) : MarketChartUM(
        donutChart = DonutChartUM.NoData(title = donutText),
        aiInsight = AiInsightUM.Hide,
    )
}

@Immutable
internal sealed class DonutChartUM(
    open val donutSegmentList: ImmutableList<DonutSegmentUM>,
) {
    /**
     * @property totalAmount value in the center of the ring
     * @property onSegmentTap invoked on every tap inside the chart — a selection, a deselection by tapping
     * the same segment again, and a tap that misses the ring alike. Repeated taps are not deduplicated.
     * @property caption line under [totalAmount]
     */
    data class Loaded(
        val totalAmount: TextReference,
        override val donutSegmentList: ImmutableList<DonutSegmentUM>,
        val onSegmentTap: () -> Unit,
        val caption: TextReference = resourceReference(R.string.market_chart_bubble_total_value),
    ) : DonutChartUM(donutSegmentList = donutSegmentList)

    data class NoData(
        val title: TextReference,
    ) : DonutChartUM(donutSegmentList = persistentListOf())
}

@Immutable
internal sealed class AiInsightUM {
    data object Hide : AiInsightUM()
    data class AskAiInsight(val askAiInsightClick: () -> Unit) : AiInsightUM()
    data class Displayed(val text: String) : AiInsightUM()
}