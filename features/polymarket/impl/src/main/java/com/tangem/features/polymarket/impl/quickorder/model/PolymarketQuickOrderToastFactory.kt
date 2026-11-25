package com.tangem.features.polymarket.impl.quickorder.model

import com.tangem.core.ui.R
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.common.formatPolymarketEnteredAmount
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM
import com.tangem.features.polymarket.impl.placeprediction.entity.title

internal object PolymarketQuickOrderToastFactory {

    private const val PARTS_SEPARATOR = " · "

    /** No toast for an order whose fill is not known yet: the sheet shows that itself. */
    fun create(result: PlaceResultUM, side: PredictionOrderSide): TangemToastMessage? = when (result) {
        is PlaceResultUM.Filled -> when (side) {
            PredictionOrderSide.BUY -> TangemToastMessage(
                label = resourceReference(
                    R.string.prediction_quick_trade_placed,
                    wrappedList(result.collateralAmount.formatPolymarketEnteredAmount()),
                ),
                appearance = TangemToast.Appearance.Info,
            )
            PredictionOrderSide.SELL -> TangemToastMessage(
                label = result.title(side = side),
                appearance = TangemToast.Appearance.Success,
            )
        }
        is PlaceResultUM.PartiallyFilled -> TangemToastMessage(
            label = result.title(side = side, partsSeparator = PARTS_SEPARATOR),
            appearance = TangemToast.Appearance.Info,
        )
        is PlaceResultUM.NotFilled -> TangemToastMessage(
            label = result.title(side = side),
            appearance = TangemToast.Appearance.Error,
        )
        is PlaceResultUM.Submitted,
        is PlaceResultUM.StillProcessing,
        -> null
    }
}