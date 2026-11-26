package com.tangem.data.polymarket.converter

import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.grow.datasource.polymarket.clob.PolymarketClobOrderFormat
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketOrderResponse
import com.tangem.utils.converter.Converter

internal object PredictionOrderStateConverter : Converter<PolymarketOrderResponse, PredictionOrderState> {

    override fun convert(value: PolymarketOrderResponse): PredictionOrderState = PredictionOrderState(
        status = value.status.toOrderStatus(),
        price = value.price?.toBigDecimalOrNull(),
        originalSize = value.originalSize?.toBigDecimalOrNull(),
        sizeMatched = value.sizeMatched?.toBigDecimalOrNull(),
    )

    private fun String?.toOrderStatus(): PredictionOrderStatus {
        val status = this?.trim()?.withStatusPrefix() ?: return PredictionOrderStatus.Other(raw = null)
        return when (status) {
            PolymarketClobOrderFormat.STATUS_MATCHED -> PredictionOrderStatus.Matched
            in PolymarketClobOrderFormat.CANCELED_STATUSES -> PredictionOrderStatus.Canceled(raw = status)
            PolymarketClobOrderFormat.STATUS_INVALID -> PredictionOrderStatus.Rejected(raw = status)
            else -> PredictionOrderStatus.Other(raw = this)
        }
    }

    private fun String.withStatusPrefix(): String = if (startsWith(PolymarketClobOrderFormat.STATUS_PREFIX)) {
        this
    } else {
        PolymarketClobOrderFormat.STATUS_PREFIX + this
    }
}