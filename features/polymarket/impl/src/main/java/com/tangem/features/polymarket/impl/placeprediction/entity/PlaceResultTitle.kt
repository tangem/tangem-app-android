package com.tangem.features.polymarket.impl.placeprediction.entity

import androidx.annotation.StringRes
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.common.formatPolymarketEnteredAmount

/** @param partsSeparator what stands between the two parts of a partial fill's title */
internal fun PlaceResultUM.title(side: PredictionOrderSide, partsSeparator: String = "\n"): TextReference =
    when (this) {
        is PlaceResultUM.Filled -> resourceReference(
            when (side) {
                PredictionOrderSide.BUY -> R.string.prediction_place_result_placed_title
                PredictionOrderSide.SELL -> R.string.prediction_close_result_sold_title
            },
            wrappedList(collateralAmount.formatPolymarketEnteredAmount()),
        )
        is PlaceResultUM.PartiallyFilled -> combinedReference(
            resourceReference(side.partialTitle()),
            stringReference(value = partsSeparator),
            resourceReference(
                R.string.prediction_place_result_partial_amount,
                wrappedList(
                    filledCollateral.formatPolymarketEnteredAmount(),
                    requestedCollateral.formatPolymarketEnteredAmount(),
                ),
            ),
        )
        is PlaceResultUM.NotFilled -> resourceReference(
            when (side) {
                PredictionOrderSide.BUY -> R.string.prediction_place_result_no_fill_title
                PredictionOrderSide.SELL -> R.string.prediction_close_result_no_fill_title
            },
        )
        is PlaceResultUM.Submitted -> resourceReference(R.string.prediction_place_result_partial_title)
        is PlaceResultUM.StillProcessing -> resourceReference(R.string.prediction_place_delayed_timeout_title)
    }

@StringRes
private fun PredictionOrderSide.partialTitle(): Int = when (this) {
    PredictionOrderSide.BUY -> R.string.prediction_place_result_partial_title
    PredictionOrderSide.SELL -> R.string.prediction_close_result_partially_sold_title
}