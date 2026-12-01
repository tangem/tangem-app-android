package com.tangem.features.polymarket.impl.quickorder.entity

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.isTradable
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal data class PolymarketQuickOrderUM(
    val eventTitle: String,
    val order: PlacePredictionUM,
    val presets: ImmutableList<AmountPresetUM>,
    val countdown: TextReference?,
    val canGoToLiveMarket: Boolean,
    val hasWindow: Boolean,
    val isStillProcessing: Boolean,
) {

    val isExpired: Boolean
        get() = hasWindow && !order.isTradable()

    val isAdjustable: Boolean
        get() = order.submit is SubmitUM.Idle && order.isTradable()
}