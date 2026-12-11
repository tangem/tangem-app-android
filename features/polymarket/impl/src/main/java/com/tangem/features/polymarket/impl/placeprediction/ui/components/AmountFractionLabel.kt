package com.tangem.features.polymarket.impl.placeprediction.ui.components

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.polymarket.impl.common.formatPolymarketPercent
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountFractionUM

internal fun AmountFractionUM.label(): TextReference = when (this) {
    AmountFractionUM.Max -> resourceReference(R.string.send_max_amount)
    else -> stringReference(percent.formatPolymarketPercent())
}