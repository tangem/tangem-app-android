package com.tangem.features.polymarket.impl.positions.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_checkmark_16
import com.tangem.core.ui.res.generated.icons.ic_heart_broken_16
import com.tangem.core.ui.res.generated.icons.ic_arrow_split_top_16
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.ds2.messagebubble.TangemMessageBubble
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketPositionResult
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketResolutionStatus
import com.tangem.features.polymarket.impl.positions.ui.state.PolymarketPositionUM
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import io.mockk.mockk
import io.mockk.verify
import com.tangem.test.core.ProvideTestModels
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketPositionUMConverterTest {

    private val converter = PolymarketPositionUMConverter()

    @Test
    fun `GIVEN remaining loss and earlier realized profit WHEN converted THEN shows only remaining pnl`() {
        // Arrange
        val position = createPolymarketPosition()
        val expected = PolymarketPositionUM(
            id = "condition:asset",
            title = stringReference("Will the event happen?"),
            iconUrl = null,
            outcomeLabel = stringReference("Yes"),
            outcomeVariant = TangemMessageBubble.Variant.Info,
            priceChange = TangemPriceChange.State(
                value = stringReference("$0.03 (0.28%)"),
                direction = TangemPriceChange.Direction.Down,
            ),
            currentValue = stringReference("$9.97"),
            result = null,
        )

        // Act
        val actual = converter.convert(position)

        // Assert
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN arbitrary outcome WHEN converted THEN preserves text and neutral colour`() {
        // Arrange
        val position = createPolymarketPosition(outcome = "Draw")

        // Act
        val actual = converter.convert(position)

        // Assert
        assertThat(actual.outcomeLabel).isEqualTo(stringReference("Draw"))
        assertThat(actual.outcomeVariant).isEqualTo(TangemMessageBubble.Variant.Neutral)
    }

    @Test
    fun `GIVEN second outcome of the market WHEN converted THEN colours it red whatever its label`() {
        // Arrange
        val position = createPolymarketPosition(outcome = "Down", outcomeIndex = 1)

        // Act
        val actual = converter.convert(position)

        // Assert
        assertThat(actual.outcomeVariant).isEqualTo(TangemMessageBubble.Variant.Error)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN explicit settlement WHEN converted THEN result does not follow pnl sign`(model: ResultModel) {
        // Arrange
        val position = createPolymarketPosition(result = model.result)

        // Act
        val actual = converter.convert(position)

        // Assert
        assertThat(actual.result).isEqualTo(
            model.badge,
        )
    }

    @Test
    fun `GIVEN active lost position with zero current value WHEN converted THEN badge shows lifetime loss`() {
        // Arrange
        val position = createPolymarketPosition(
            result = PolymarketPositionResult.LOST,
            currentValue = BigDecimal.ZERO,
            cashPnl = BigDecimal("-10"),
            realizedPnl = BigDecimal("2"),
        )

        // Act
        val actual = converter.convert(position)

        // Assert
        assertThat(actual.result?.text).isEqualTo(
            resourceReference(
                R.string.prediction_positions_result_amount,
                wrappedList(resourceReference(R.string.prediction_positions_lost), "$8.00"),
            ),
        )
    }

    private fun provideTestModels() = listOf(
        ResultModel(
            PolymarketPositionResult.WON,
            TangemBadgeUM(
                text = resourceReference(
                    R.string.prediction_positions_result_amount,
                    wrappedList(resourceReference(R.string.prediction_positions_won), "$9.97"),
                ),
                status = TangemBadge.Status.Success,
                variant = TangemBadge.Variant.Solid,
                size = TangemBadge.Size.X6,
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_checkmark_16),
            ),
        ),
        ResultModel(
            PolymarketPositionResult.LOST,
            TangemBadgeUM(
                text = resourceReference(
                    R.string.prediction_positions_result_amount,
                    wrappedList(resourceReference(R.string.prediction_positions_lost), "$11.97"),
                ),
                status = TangemBadge.Status.Error,
                size = TangemBadge.Size.X6,
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_heart_broken_16),
            ),
        ),
        ResultModel(
            PolymarketPositionResult.SPLIT,
            TangemBadgeUM(
                text = resourceReference(
                    R.string.prediction_positions_result_amount,
                    wrappedList(resourceReference(R.string.prediction_positions_split), "$9.97"),
                ),
                size = TangemBadge.Size.X6,
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_arrow_split_top_16),
            ),
        ),
        ResultModel(
            PolymarketPositionResult.UNKNOWN,
            TangemBadgeUM(text = resourceReference(R.string.prediction_positions_unknown), size = TangemBadge.Size.X6),
        ),
    )

    @ParameterizedTest
    @EnumSource(PolymarketResolutionStatus::class)
    fun `GIVEN any resolution state WHEN card tapped THEN the position opens`(status: PolymarketResolutionStatus) {
        // Arrange
        val onClick: (PolymarketPosition.Open) -> Unit = mockk(relaxed = true)
        val position = createPolymarketPosition(resolutionStatus = status)

        // Act
        val card = PolymarketPositionUMConverter(onClick).convert(position)
        card.onClick?.invoke()

        // Assert
        verify(exactly = 1) { onClick(position) }
    }

    @Test
    fun `GIVEN finished history WHEN converted with callback THEN has no details action`() {
        // Arrange
        val onClick: (PolymarketPosition.Open) -> Unit = mockk(relaxed = true)

        // Act
        val card = PolymarketPositionUMConverter(onClick).convert(createClosedPolymarketPosition())

        // Assert
        assertThat(card.onClick).isNull()
    }

    @ParameterizedTest
    @EnumSource(PolymarketPositionResult::class)
    fun `GIVEN redeemable position WHEN card tapped THEN passes the real position`(result: PolymarketPositionResult) {
        // Arrange
        val onClick: (PolymarketPosition.Open) -> Unit = mockk(relaxed = true)
        val position = createPolymarketPosition(result = result, resolutionStatus = PolymarketResolutionStatus.RESOLVED)
            .copy(isRedeemable = true)

        // Act
        val card = PolymarketPositionUMConverter(onClick).convert(position)
        card.onClick?.invoke()

        // Assert
        verify(exactly = 1) { onClick(position) }
    }
    data class ResultModel(val result: PolymarketPositionResult, val badge: TangemBadgeUM)
}