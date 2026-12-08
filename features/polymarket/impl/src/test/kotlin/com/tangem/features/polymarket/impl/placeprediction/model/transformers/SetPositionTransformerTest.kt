package com.tangem.features.polymarket.impl.placeprediction.model.transformers

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.outcomeAccent
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.positions.model.createPolymarketPosition
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class SetPositionTransformerTest {

    @Test
    fun `GIVEN sell shows the match pick WHEN position is re-read without a presentation THEN the pick stays`() {
        // Arrange
        val pick = PolymarketOutcomePresentation(
            title = stringReference("ARS"),
            accent = PolymarketOutcomeAccent.Error,
        )
        val shown = SetPositionTransformer(position = createPolymarketPosition(), outcomePresentation = pick)
            .transform(PlacePredictionUM.initial(side = PredictionOrderSide.SELL))

        // Act
        val reread = SetPositionTransformer(position = createPolymarketPosition().copy(size = BigDecimal.TEN))
            .transform(shown)

        // Assert
        assertThat(reread.market.outcomeTitle).isEqualTo(stringReference("ARS"))
        assertThat(reread.market.outcomeAccent).isEqualTo(PolymarketOutcomeAccent.Error)
    }

    @Test
    fun `GIVEN sell shows no outcome yet WHEN position arrives THEN the position outcome is shown`() {
        // Arrange
        val position = createPolymarketPosition()

        // Act
        val state = SetPositionTransformer(position = position)
            .transform(PlacePredictionUM.initial(side = PredictionOrderSide.SELL))

        // Assert
        assertThat(state.market.outcomeTitle).isEqualTo(stringReference(position.outcome))
        assertThat(state.market.outcomeAccent).isEqualTo(position.outcomeAccent)
    }

    @Test
    fun `GIVEN match pick with blank label WHEN position arrives THEN position outcome is shown with the pick accent`() {
        // Arrange
        val position = createPolymarketPosition(outcome = "Yes")
        val pick = PolymarketOutcomePresentation(title = null, accent = PolymarketOutcomeAccent.Neutral)

        // Act
        val state = SetPositionTransformer(position = position, outcomePresentation = pick)
            .transform(PlacePredictionUM.initial(side = PredictionOrderSide.SELL))

        // Assert
        assertThat(state.market.outcomeTitle).isEqualTo(stringReference("Yes"))
        assertThat(state.market.outcomeAccent).isEqualTo(PolymarketOutcomeAccent.Neutral)
    }
}