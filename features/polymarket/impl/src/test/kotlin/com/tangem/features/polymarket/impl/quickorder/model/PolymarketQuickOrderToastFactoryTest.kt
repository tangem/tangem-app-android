package com.tangem.features.polymarket.impl.quickorder.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.R
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketQuickOrderToastFactoryTest {

    private val defaultLocale = Locale.getDefault()

    @BeforeEach
    fun pinLocale() {
        Locale.setDefault(Locale.US)
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a result the sheet leaves to a toast WHEN create THEN the toast words it for the side`(model: Model) {
        // Act
        val actual = PolymarketQuickOrderToastFactory.create(result = model.result, side = model.side)

        // Assert
        assertThat(actual?.label to actual?.appearance).isEqualTo(model.label to model.appearance)
    }

    @ParameterizedTest
    @EnumSource(PredictionOrderSide::class)
    fun `GIVEN an order whose fill is not known yet WHEN create THEN there is no toast`(side: PredictionOrderSide) {
        // Act
        val actual = listOf(PlaceResultUM.StillProcessing(PLACED_AT), PlaceResultUM.Submitted(PLACED_AT))
            .map { PolymarketQuickOrderToastFactory.create(result = it, side = side) }

        // Assert
        assertThat(actual).containsExactly(null, null)
    }

    @Test
    fun `GIVEN a filled purchase WHEN create THEN the toast can be closed and has no action`() {
        // Act
        val actual = PolymarketQuickOrderToastFactory.create(result = FILLED, side = PredictionOrderSide.BUY)

        // Assert
        assertThat(actual?.isClosable to actual?.actionLabel).isEqualTo(true to null)
    }

    private fun provideTestModels() = listOf(
        Model(
            result = FILLED,
            side = PredictionOrderSide.BUY,
            label = resourceReference(R.string.prediction_quick_trade_placed, wrappedList("$25")),
            appearance = TangemToast.Appearance.Info,
        ),
        Model(
            result = FILLED.copy(collateralAmount = BigDecimal("75.5")),
            side = PredictionOrderSide.SELL,
            label = resourceReference(R.string.prediction_close_result_sold_title, wrappedList("$75.50")),
            appearance = TangemToast.Appearance.Success,
        ),
        Model(
            result = PARTIAL,
            side = PredictionOrderSide.BUY,
            label = partial(R.string.prediction_place_result_partial_title),
            appearance = TangemToast.Appearance.Info,
        ),
        Model(
            result = PARTIAL,
            side = PredictionOrderSide.SELL,
            label = partial(R.string.prediction_close_result_partially_sold_title),
            appearance = TangemToast.Appearance.Info,
        ),
        Model(
            result = PlaceResultUM.NotFilled(PLACED_AT),
            side = PredictionOrderSide.BUY,
            label = resourceReference(R.string.prediction_place_result_no_fill_title),
            appearance = TangemToast.Appearance.Error,
        ),
        Model(
            result = PlaceResultUM.NotFilled(PLACED_AT),
            side = PredictionOrderSide.SELL,
            label = resourceReference(R.string.prediction_close_result_no_fill_title),
            appearance = TangemToast.Appearance.Error,
        ),
    )

    private fun partial(titleId: Int): TextReference = combinedReference(
        resourceReference(titleId),
        stringReference(value = " · "),
        resourceReference(R.string.prediction_place_result_partial_amount, wrappedList("$10", "$25")),
    )

    data class Model(
        val result: PlaceResultUM,
        val side: PredictionOrderSide,
        val label: TextReference,
        val appearance: TangemToast.Appearance,
    )

    private companion object {
        const val PLACED_AT = 1_787_300_000_000L
        val FILLED = PlaceResultUM.Filled(placedAt = PLACED_AT, collateralAmount = BigDecimal(25), shares = BigDecimal(50))
        val PARTIAL = PlaceResultUM.PartiallyFilled(
            placedAt = PLACED_AT,
            filledCollateral = BigDecimal(10),
            requestedCollateral = BigDecimal(25),
            shares = BigDecimal(20),
        )
    }
}