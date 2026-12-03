package com.tangem.features.polymarket.impl.placeprediction.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PredictionOrderFees
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PlaceResultUMConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun convert(model: ConvertModel) {
        // Act
        val actual = convert(result = model.result, side = model.side)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN a partial fill WHEN converted THEN the spent figure is the exchange's own`() {
        // Arrange
        val spent = BigDecimal("13.370000")

        // Act
        val actual = convert(result = result(shares = QUOTED_SHARES.half(), collateral = spent))

        // Assert
        assertThat(actual).isEqualTo(
            PlaceOutcome.Reportable(
                result = PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = spent,
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = QUOTED_SHARES.half(),
                    total = BigDecimal("14.07"),
                ),
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("providePartialSellModels")
    fun `GIVEN a partial sell WHEN converted THEN the total is the fill net of its share of the fee`(
        model: PartialSellModel,
    ) {
        // Act
        val actual = convert(
            result = result(side = PredictionOrderSide.SELL, shares = model.shares, collateral = model.received),
            side = PredictionOrderSide.SELL,
        )

        // Assert
        assertThat(actual).isEqualTo(
            PlaceOutcome.Reportable(
                result = PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = model.received,
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = model.shares,
                    total = model.expectedTotal,
                    executionPrice = model.expectedPrice,
                ),
            ),
        )
    }

    internal data class PartialSellModel(
        val name: String,
        val shares: BigDecimal,
        val received: BigDecimal,
        val expectedTotal: BigDecimal,
        val expectedPrice: BigDecimal,
    ) {
        override fun toString(): String = name
    }

    private fun providePartialSellModels() = listOf(
        PartialSellModel(
            name = "half the shares bear half the fee",
            shares = QUOTED_SHARES.half(),
            received = BigDecimal("36.000000"),
            expectedTotal = BigDecimal("35.30"),
            expectedPrice = BigDecimal("0.7349999975500000"),
        ),
        PartialSellModel(
            name = "a quarter of the shares bear a quarter of the fee",
            shares = BigDecimal("24.489796"),
            received = BigDecimal("18.000000"),
            expectedTotal = BigDecimal("17.65"),
            expectedPrice = BigDecimal("0.7349999975500000"),
        ),
        PartialSellModel(
            name = "the proceeds round down to cents",
            shares = BigDecimal("32.653061"),
            received = BigDecimal("24.002000"),
            expectedTotal = BigDecimal("23.53"),
            expectedPrice = BigDecimal("0.7350612550535461"),
        ),
        PartialSellModel(
            name = "a fee above the proceeds leaves nothing",
            shares = BigDecimal("0.979592"),
            received = BigDecimal("0.001000"),
            expectedTotal = BigDecimal("0.00"),
            expectedPrice = BigDecimal("0.001020833163194473"),
        ),
        PartialSellModel(
            name = "the fill ratio follows the shares, not the collateral",
            shares = QUOTED_SHARES.half(),
            received = BigDecimal("30.000000"),
            expectedTotal = BigDecimal("29.30"),
            expectedPrice = BigDecimal("0.6124999979583333"),
        ),
    )

    @Test
    fun `GIVEN the collateral leg is short WHEN the shares are whole THEN the fill is full`() {
        // Arrange
        val truncated = QUOTED_AMOUNT - BigDecimal("0.000002")

        // Act
        val actual = convert(result = result(collateral = truncated))

        // Assert
        assertThat(actual).isEqualTo(
            PlaceOutcome.Reportable(result = filled(shares = QUOTED_SHARES).copy(collateralAmount = truncated)),
        )
    }

    @ParameterizedTest
    @EnumSource(PredictionOrderSide::class)
    fun `GIVEN a full fill WHEN converted THEN the actual exchanged amount is shown`(side: PredictionOrderSide) {
        val amount = BigDecimal("70.25")
        val total = when (side) {
            PredictionOrderSide.BUY -> BigDecimal("71.65")
            PredictionOrderSide.SELL -> BigDecimal("68.85")
        }
        val executionPrice = when (side) {
            PredictionOrderSide.BUY -> null
            PredictionOrderSide.SELL -> BigDecimal("0.7171354142762153")
        }

        val actual = convert(result = result(side = side, collateral = amount), side = side)

        assertThat(actual).isEqualTo(
            PlaceOutcome.Reportable(
                result = filled(shares = QUOTED_SHARES).copy(
                    collateralAmount = amount,
                    total = total,
                    executionPrice = executionPrice,
                ),
            ),
        )
    }

    @ParameterizedTest
    @EnumSource(PredictionOrderSide::class)
    fun `GIVEN a full fill without its actual amount WHEN converted THEN the outcome stays unconfirmed`(
        side: PredictionOrderSide,
    ) {
        val actual = convert(result = result(side = side, collateral = null), side = side)

        assertThat(actual).isEqualTo(PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)))
    }

    @Test
    fun `GIVEN the book beat the worst case WHEN more shares were filled THEN the fill is full`() {
        // Arrange
        val better = QUOTED_SHARES + BigDecimal("4.5")

        // Act
        val actual = convert(result = result(shares = better))

        // Assert
        assertThat(actual).isEqualTo(PlaceOutcome.Reportable(result = filled(shares = better)))
    }

    @Test
    fun `GIVEN a sell WHEN the money leg is zero THEN the shares still decide the fill`() {
        // Act
        val actual = convert(
            result = result(side = PredictionOrderSide.SELL, collateral = BigDecimal.ZERO),
            side = PredictionOrderSide.SELL,
        )

        // Assert
        assertThat(actual).isEqualTo(
            PlaceOutcome.Reportable(
                result = filled(shares = QUOTED_SHARES).copy(
                    collateralAmount = BigDecimal.ZERO,
                    total = BigDecimal("0.00"),
                ),
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideSellExecutionPriceModels")
    fun `GIVEN a matched sell WHEN converted THEN the execution price is the money received per share sold`(
        model: SellExecutionPriceModel,
    ) {
        // Act
        val actual = convert(
            result = result(side = PredictionOrderSide.SELL, shares = model.sold, collateral = model.received),
            side = PredictionOrderSide.SELL,
        )

        // Assert
        assertThat(actual).isEqualTo(PlaceOutcome.Reportable(result = model.expected))
    }

    internal data class SellExecutionPriceModel(
        val name: String,
        val sold: BigDecimal,
        val received: BigDecimal,
        val expected: PlaceResultUM,
    ) {
        override fun toString(): String = name
    }

    private fun provideSellExecutionPriceModels() = listOf(
        SellExecutionPriceModel(
            name = "a full sell below the quote is priced by its fill",
            sold = QUOTED_SHARES,
            received = BigDecimal("66.612245"),
            expected = PlaceResultUM.Filled(
                placedAt = PLACED_AT,
                collateralAmount = BigDecimal("66.612245"),
                shares = QUOTED_SHARES,
                fee = QUOTED_FEE,
                total = BigDecimal("65.21"),
                executionPrice = BigDecimal("0.6799999987750000"),
            ),
        ),
        SellExecutionPriceModel(
            name = "a partial sell is priced by its fill",
            sold = BigDecimal("0.5"),
            received = BigDecimal("0.34"),
            expected = PlaceResultUM.PartiallyFilled(
                placedAt = PLACED_AT,
                filledCollateral = BigDecimal("0.34"),
                requestedCollateral = QUOTED_AMOUNT,
                shares = BigDecimal("0.5"),
                total = BigDecimal("0.33"),
                executionPrice = BigDecimal("0.68"),
            ),
        ),
        SellExecutionPriceModel(
            name = "the price is left unrounded for the display to round once",
            sold = BigDecimal("2"),
            received = BigDecimal("1.224999"),
            expected = PlaceResultUM.PartiallyFilled(
                placedAt = PLACED_AT,
                filledCollateral = BigDecimal("1.224999"),
                requestedCollateral = QUOTED_AMOUNT,
                shares = BigDecimal("2"),
                total = BigDecimal("1.19"),
                executionPrice = BigDecimal("0.6124995"),
            ),
        ),
        SellExecutionPriceModel(
            name = "a fill without proceeds has no execution price",
            sold = QUOTED_SHARES,
            received = BigDecimal.ZERO,
            expected = PlaceResultUM.Filled(
                placedAt = PLACED_AT,
                collateralAmount = BigDecimal.ZERO,
                shares = QUOTED_SHARES,
                fee = QUOTED_FEE,
                total = BigDecimal("0.00"),
                executionPrice = null,
            ),
        ),
        SellExecutionPriceModel(
            name = "a partial fill without proceeds has no execution price",
            sold = BigDecimal("48.979592"),
            received = BigDecimal.ZERO,
            expected = PlaceResultUM.PartiallyFilled(
                placedAt = PLACED_AT,
                filledCollateral = BigDecimal.ZERO,
                requestedCollateral = QUOTED_AMOUNT,
                shares = BigDecimal("48.979592"),
                total = BigDecimal("0.00"),
                executionPrice = null,
            ),
        ),
    )

    @Test
    fun `GIVEN a delayed sell WHEN read back THEN the execution price is the order's price`() {
        // Act
        val actual = PlaceResultUMConverter.convert(
            order = readBack(sizeMatched = ORDERED_SHARES),
            quote = SELL_QUOTE,
            placedAt = PLACED_AT,
        )

        // Assert
        assertThat(actual).isEqualTo(
            PlaceOutcome.Reportable(
                result = PlaceResultUM.Filled(
                    placedAt = PLACED_AT,
                    collateralAmount = BigDecimal("73.50"),
                    shares = ORDERED_SHARES,
                    fee = QUOTED_FEE,
                    total = BigDecimal("72.10"),
                    executionPrice = LIMIT_PRICE,
                ),
            ),
        )
    }

    internal data class ConvertModel(
        val result: PredictionPlaceOrderResult,
        val expected: PlaceOutcome,
        val side: PredictionOrderSide = PredictionOrderSide.BUY,
    )

    private fun provideTestModels() = listOf(
        ConvertModel(
            result = result(),
            expected = PlaceOutcome.Reportable(filled(shares = QUOTED_SHARES)),
        ),
        ConvertModel(
            result = result(status = " MATCHED "),
            expected = PlaceOutcome.Reportable(filled(shares = QUOTED_SHARES)),
        ),
        ConvertModel(
            result = result(shares = BigDecimal("97.9591840")),
            expected = PlaceOutcome.Reportable(filled(shares = BigDecimal("97.9591840"))),
        ),
        ConvertModel(
            result = result(shares = QUOTED_SHARES - BigDecimal("0.000001"), collateral = BigDecimal("71.999999")),
            expected = PlaceOutcome.Reportable(
                PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = BigDecimal("71.999999"),
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = QUOTED_SHARES - BigDecimal("0.000001"),
                    total = BigDecimal("73.40"),
                ),
            ),
        ),
        ConvertModel(
            result = result(shares = BigDecimal.ZERO),
            expected = PlaceOutcome.Anomalous(reason = ZERO_SHARES_REASON),
        ),
        ConvertModel(
            result = result(shares = null),
            expected = PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)),
        ),
        ConvertModel(
            result = result(shares = QUOTED_SHARES.half(), collateral = null),
            expected = PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)),
        ),
        ConvertModel(
            result = result(shares = QUOTED_SHARES + BigDecimal.ONE),
            expected = PlaceOutcome.Reportable(filled(shares = QUOTED_SHARES + BigDecimal.ONE)),
        ),
        ConvertModel(
            result = result(status = "delayed"),
            expected = PlaceOutcome.Delayed(orderId = ORDER_ID, placedAt = PLACED_AT),
        ),
        ConvertModel(
            result = result(status = " Delayed ", shares = null, collateral = null),
            expected = PlaceOutcome.Delayed(orderId = ORDER_ID, placedAt = PLACED_AT),
        ),
        ConvertModel(
            result = result(status = "delayed", orderId = null),
            expected = PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)),
        ),
        ConvertModel(
            result = result(status = "delayed", orderId = " "),
            expected = PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)),
        ),
        ConvertModel(
            result = result(status = "live"),
            expected = PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)),
        ),
        ConvertModel(
            result = result(status = null),
            expected = PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)),
        ),
        ConvertModel(
            side = PredictionOrderSide.SELL,
            result = result(side = PredictionOrderSide.SELL),
            expected = PlaceOutcome.Reportable(
                filled(shares = QUOTED_SHARES).copy(total = SOLD_TOTAL, executionPrice = BigDecimal("0.7349999975500000")),
            ),
        ),
        ConvertModel(
            side = PredictionOrderSide.SELL,
            result = result(
                side = PredictionOrderSide.SELL,
                shares = QUOTED_SHARES.half(),
                collateral = BigDecimal("36.000000"),
            ),
            expected = PlaceOutcome.Reportable(
                PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = BigDecimal("36.000000"),
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = QUOTED_SHARES.half(),
                    total = BigDecimal("35.30"),
                    executionPrice = BigDecimal("0.7349999975500000"),
                ),
            ),
        ),
        ConvertModel(
            side = PredictionOrderSide.SELL,
            result = result(side = PredictionOrderSide.SELL, shares = BigDecimal.ZERO),
            expected = PlaceOutcome.Anomalous(reason = ZERO_SHARES_REASON),
        ),
        ConvertModel(
            side = PredictionOrderSide.SELL,
            result = result(side = PredictionOrderSide.SELL, shares = null),
            expected = PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)),
        ),
        ConvertModel(
            side = PredictionOrderSide.SELL,
            result = result(side = PredictionOrderSide.SELL, shares = QUOTED_SHARES.half(), collateral = null),
            expected = PlaceOutcome.Reportable(PlaceResultUM.StillProcessing(placedAt = PLACED_AT)),
        ),
        ConvertModel(
            side = PredictionOrderSide.SELL,
            result = result(side = PredictionOrderSide.SELL, shares = QUOTED_SHARES + BigDecimal.ONE),
            expected = PlaceOutcome.Reportable(
                filled(shares = QUOTED_SHARES + BigDecimal.ONE).copy(
                    total = SOLD_TOTAL,
                    executionPrice = BigDecimal("0.7275726930003788"),
                ),
            ),
        ),
    )

    @ParameterizedTest
    @MethodSource("provideReadBackModels")
    fun convertReadBack(model: ReadBackModel) {
        // Act
        val actual = PlaceResultUMConverter.convert(
            order = model.order,
            quote = model.quote,
            placedAt = PLACED_AT,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class ReadBackModel(
        val name: String,
        val order: PredictionOrderState,
        val expected: PlaceOutcome,
        val quote: PredictionOrderQuote = QUOTE,
    ) {
        override fun toString(): String = name
    }

    private fun provideReadBackModels() = listOf(
        ReadBackModel(
            name = "a matched order as the exchange sent it is a full fill",
            order = readBack(
                sizeMatched = BigDecimal("6.993007"),
                originalSize = BigDecimal("6.75675"),
                price = BigDecimal("0.148"),
            ),
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.Filled(
                    placedAt = PLACED_AT,
                    collateralAmount = BigDecimal("1.03"),
                    shares = BigDecimal("6.993007"),
                    fee = QUOTED_FEE,
                    total = BigDecimal("2.44"),
                ),
            ),
        ),
        ReadBackModel(
            name = "the whole size matched is a full fill spent at the order's price",
            order = readBack(sizeMatched = ORDERED_SHARES),
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.Filled(
                    placedAt = PLACED_AT,
                    collateralAmount = BigDecimal("73.50"),
                    shares = ORDERED_SHARES,
                    fee = QUOTED_FEE,
                    total = BigDecimal("74.90"),
                ),
            ),
        ),
        ReadBackModel(
            name = "more than the size is still a full fill",
            order = readBack(sizeMatched = ORDERED_SHARES + BigDecimal.ONE),
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.Filled(
                    placedAt = PLACED_AT,
                    collateralAmount = BigDecimal("74.24"),
                    shares = ORDERED_SHARES + BigDecimal.ONE,
                    fee = QUOTED_FEE,
                    total = BigDecimal("75.64"),
                ),
            ),
        ),
        ReadBackModel(
            name = "a partial fill is spent at the order's price, half up to cents",
            order = readBack(sizeMatched = BigDecimal("33.333333")),
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = BigDecimal("24.50"),
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = BigDecimal("33.333333"),
                    total = BigDecimal("24.97"),
                ),
            ),
        ),
        ReadBackModel(
            name = "a full sell nets the fee from the unrounded proceeds",
            order = readBack(sizeMatched = ORDERED_SHARES, price = BigDecimal("0.73505")),
            quote = SELL_QUOTE,
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.Filled(
                    placedAt = PLACED_AT,
                    collateralAmount = BigDecimal("73.51"),
                    shares = ORDERED_SHARES,
                    fee = QUOTED_FEE,
                    total = BigDecimal("72.10"),
                    executionPrice = BigDecimal("0.73505"),
                ),
            ),
        ),
        ReadBackModel(
            name = "a partial sell just short of the order size nets less than the full fee",
            order = readBack(sizeMatched = BigDecimal("99")),
            quote = SELL_QUOTE,
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = BigDecimal("72.77"),
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = BigDecimal("99"),
                    total = BigDecimal("71.37"),
                    executionPrice = LIMIT_PRICE,
                ),
            ),
        ),
        ReadBackModel(
            name = "two thirds of the order net exactly two thirds of the fee",
            order = readBack(sizeMatched = BigDecimal("2"), originalSize = BigDecimal("3"), price = BigDecimal("2")),
            quote = SELL_QUOTE.copy(fees = SELL_QUOTE.fees.copy(total = BigDecimal("3"))),
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = BigDecimal("4.00"),
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = BigDecimal("2"),
                    total = BigDecimal("2.00"),
                    executionPrice = BigDecimal("2"),
                ),
            ),
        ),
        ReadBackModel(
            name = "a partial sell nets its share of the fee from the proceeds",
            order = readBack(sizeMatched = QUOTED_SHARES.half()),
            quote = SELL_QUOTE,
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = BigDecimal("36.00"),
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = QUOTED_SHARES.half(),
                    total = BigDecimal("35.31"),
                    executionPrice = LIMIT_PRICE,
                ),
            ),
        ),
        ReadBackModel(
            name = "without quoted shares the fee is still shared by the ordered size",
            order = readBack(sizeMatched = QUOTED_SHARES.half()),
            quote = SELL_QUOTE.copy(shares = BigDecimal.ZERO),
            expected = PlaceOutcome.Reportable(
                result = PlaceResultUM.PartiallyFilled(
                    placedAt = PLACED_AT,
                    filledCollateral = BigDecimal("36.00"),
                    requestedCollateral = QUOTED_AMOUNT,
                    shares = QUOTED_SHARES.half(),
                    total = BigDecimal("35.31"),
                    executionPrice = LIMIT_PRICE,
                ),
            ),
        ),
        ReadBackModel(
            name = "a matched order with nothing filled is an anomaly",
            order = readBack(sizeMatched = BigDecimal.ZERO),
            expected = PlaceOutcome.Anomalous(reason = ZERO_SHARES_REASON),
        ),
        ReadBackModel(
            name = "a fill whose size cannot be read is no fill",
            order = readBack(sizeMatched = null),
            expected = PlaceOutcome.Anomalous(reason = ZERO_SHARES_REASON),
        ),
        ReadBackModel(
            name = "an order whose size cannot be read is an anomaly",
            order = readBack(sizeMatched = BigDecimal.TEN, originalSize = null),
            expected = PlaceOutcome.Anomalous(reason = UNREADABLE_FILL_REASON),
        ),
        ReadBackModel(
            name = "a fill without a price cannot be spent and is an anomaly",
            order = readBack(sizeMatched = BigDecimal.TEN, price = null),
            expected = PlaceOutcome.Anomalous(reason = UNREADABLE_FILL_REASON),
        ),
    )

    private fun convert(
        result: PredictionPlaceOrderResult,
        side: PredictionOrderSide = PredictionOrderSide.BUY,
    ) = PlaceResultUMConverter.convert(
        result = result,
        side = side,
        quote = QUOTE,
        placedAt = PLACED_AT,
    )

    private companion object {
        val QUOTED_AMOUNT: BigDecimal = BigDecimal("72.000000")
        val QUOTED_SHARES: BigDecimal = BigDecimal("97.959184")
        val QUOTED_FEE: BigDecimal = BigDecimal("1.40")
        val QUOTED_TOTAL: BigDecimal = BigDecimal("73.40")
        val SOLD_TOTAL: BigDecimal = BigDecimal("70.60")
        val QUOTE = PredictionOrderQuote(
            status = PredictionQuoteStatus.FULL,
            side = PredictionOrderSide.BUY,
            shares = QUOTED_SHARES,
            notional = QUOTED_AMOUNT,
            expectedExecutionAmount = QUOTED_SHARES,
            averagePrice = BigDecimal("0.735"),
            worstCasePrice = BigDecimal("0.74"),
            fees = PredictionOrderFees(market = BigDecimal("1.00"), builder = BigDecimal("0.40"), total = QUOTED_FEE),
            total = QUOTED_TOTAL,
            builderCode = "0xbuilder",
            minOrderSize = BigDecimal("5"),
            minOrderAmount = BigDecimal.ONE,
            tickSize = BigDecimal("0.001"),
            isLive = false,
            version = PolymarketMarketVersion.V1,
            exchange = null,
            signingDomainVersion = null,
        )
        val SELL_QUOTE = QUOTE.copy(side = PredictionOrderSide.SELL)
        const val PLACED_AT = 1_787_300_000_000L
        const val ZERO_SHARES_REASON = "The exchange matched the order and filled no shares"
        const val UNREADABLE_FILL_REASON = "The exchange matched the order, but its fill cannot be read"

        fun BigDecimal.half(): BigDecimal = divide(BigDecimal("2"))

        fun filled(shares: BigDecimal) = PlaceResultUM.Filled(
            placedAt = PLACED_AT,
            collateralAmount = QUOTED_AMOUNT,
            shares = shares,
            fee = QUOTED_FEE,
            total = QUOTED_TOTAL,
        )

        const val ORDER_ID = "0x6b2e"
        val ORDERED_SHARES: BigDecimal = BigDecimal("100")
        val LIMIT_PRICE: BigDecimal = BigDecimal("0.735")

        fun readBack(
            sizeMatched: BigDecimal?,
            originalSize: BigDecimal? = ORDERED_SHARES,
            price: BigDecimal? = LIMIT_PRICE,
        ) = PredictionOrderState(
            status = PredictionOrderStatus.Matched,
            price = price,
            originalSize = originalSize,
            sizeMatched = sizeMatched,
        )

        fun result(
            status: String? = "matched",
            shares: BigDecimal? = QUOTED_SHARES,
            collateral: BigDecimal? = QUOTED_AMOUNT,
            orderId: String? = ORDER_ID,
            side: PredictionOrderSide = PredictionOrderSide.BUY,
        ) = PredictionPlaceOrderResult(
            isSuccess = true,
            orderId = orderId,
            status = status,
            makingAmount = if (side == PredictionOrderSide.BUY) collateral else shares,
            takingAmount = if (side == PredictionOrderSide.BUY) shares else collateral,
            transactionHashes = listOf("0xdead"),
            errorMessage = null,
        )
    }
}