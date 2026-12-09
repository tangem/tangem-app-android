package com.tangem.features.polymarket.impl.main.ui.state

import androidx.compose.runtime.Immutable

@Immutable
internal sealed interface PolymarketPositionsSectionUM {

    data class Legacy(val state: PolymarketPositionsPreviewUM) : PolymarketPositionsSectionUM

    data class Summary(val state: PolymarketMyPredictionsRowUM) : PolymarketPositionsSectionUM
}