package com.tangem.data.polymarket.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketOrderResponse
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionOrderStateConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun status(model: StatusModel) {
        // Act
        val actual = PredictionOrderStateConverter.convert(response(status = model.raw))

        // Assert
        assertThat(actual).isEqualTo(
            PredictionOrderState(
                status = model.expected,
                price = BigDecimal("0.148"),
                originalSize = BigDecimal("6.75675"),
                sizeMatched = BigDecimal("6.993007"),
            ),
        )
    }

    @Test
    fun `GIVEN the order the exchange sent WHEN converted THEN sizes and price are read as plain decimals`() {
        // Act
        val actual = PredictionOrderStateConverter.convert(response(status = "MATCHED"))

        // Assert
        assertThat(actual).isEqualTo(
            PredictionOrderState(
                status = PredictionOrderStatus.Matched,
                price = BigDecimal("0.148"),
                originalSize = BigDecimal("6.75675"),
                sizeMatched = BigDecimal("6.993007"),
            ),
        )
    }

    @Test
    fun `GIVEN unreadable numbers WHEN converted THEN they are absent rather than a failure`() {
        // Act
        val actual = PredictionOrderStateConverter.convert(
            response(status = "ORDER_STATUS_MATCHED", price = "n/a", originalSize = null, sizeMatched = ""),
        )

        // Assert
        assertThat(actual).isEqualTo(
            PredictionOrderState(
                status = PredictionOrderStatus.Matched,
                price = null,
                originalSize = null,
                sizeMatched = null,
            ),
        )
    }

    internal data class StatusModel(val raw: String?, val expected: PredictionOrderStatus)

    private fun provideTestModels() = listOf(
        StatusModel(raw = "MATCHED", expected = PredictionOrderStatus.Matched),
        StatusModel(raw = " MATCHED ", expected = PredictionOrderStatus.Matched),
        StatusModel(raw = "ORDER_STATUS_MATCHED", expected = PredictionOrderStatus.Matched),
        StatusModel(raw = "LIVE", expected = PredictionOrderStatus.Other(raw = "LIVE")),
        StatusModel(raw = "CANCELED", expected = PredictionOrderStatus.Canceled(raw = "ORDER_STATUS_CANCELED")),
        StatusModel(
            raw = "CANCELED_MARKET_RESOLVED",
            expected = PredictionOrderStatus.Canceled(raw = "ORDER_STATUS_CANCELED_MARKET_RESOLVED"),
        ),
        StatusModel(raw = "INVALID", expected = PredictionOrderStatus.Rejected(raw = "ORDER_STATUS_INVALID")),
        StatusModel(raw = " ORDER_STATUS_MATCHED ", expected = PredictionOrderStatus.Matched),
        StatusModel(raw = "ORDER_STATUS_LIVE", expected = PredictionOrderStatus.Other(raw = "ORDER_STATUS_LIVE")),
        StatusModel(
            raw = "ORDER_STATUS_CANCELED",
            expected = PredictionOrderStatus.Canceled(raw = "ORDER_STATUS_CANCELED"),
        ),
        StatusModel(
            raw = "ORDER_STATUS_CANCELED_MARKET_RESOLVED",
            expected = PredictionOrderStatus.Canceled(raw = "ORDER_STATUS_CANCELED_MARKET_RESOLVED"),
        ),
        StatusModel(
            raw = " ORDER_STATUS_INVALID ",
            expected = PredictionOrderStatus.Rejected(raw = "ORDER_STATUS_INVALID"),
        ),
        StatusModel(
            raw = "ORDER_STATUS_UNMATCHED",
            expected = PredictionOrderStatus.Other(raw = "ORDER_STATUS_UNMATCHED"),
        ),
        StatusModel(raw = "matched", expected = PredictionOrderStatus.Other(raw = "matched")),
        StatusModel(raw = null, expected = PredictionOrderStatus.Other(raw = null)),
    )

    private fun response(
        status: String?,
        price: String? = "0.148",
        originalSize: String? = "6.75675",
        sizeMatched: String? = "6.993007",
    ) = PolymarketOrderResponse(
        id = "0x6b2e",
        status = status,
        price = price,
        originalSize = originalSize,
        sizeMatched = sizeMatched,
    )
}