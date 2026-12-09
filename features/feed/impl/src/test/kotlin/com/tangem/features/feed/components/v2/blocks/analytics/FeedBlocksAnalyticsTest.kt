package com.tangem.features.feed.components.v2.blocks.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class FeedBlocksAnalyticsTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val shtorkaExpansion = MutableStateFlow(ShtorkaExpansion.FULL)

    private val analytics = FeedBlocksAnalytics(
        analyticsEventHandler = analyticsEventHandler,
        shtorkaExpansion = shtorkaExpansion,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
        shtorkaExpansion.value = ShtorkaExpansion.FULL
    }

    @ParameterizedTest
    @ProvideTestModels
    fun shtorkaState(model: ShtorkaStateModel) {
        // Arrange
        shtorkaExpansion.value = model.expansion

        // Act
        analytics.onForYouClicked()

        // Assert
        assertThat(capturedEvent().params).containsExactly("Shtorka State", model.expectedState)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN shtorka expansion WHEN add account clicked THEN markets source and state reported`(
        model: ShtorkaStateModel,
    ) {
        // Arrange
        shtorkaExpansion.value = model.expansion

        // Act
        analytics.onAddAccountClicked()

        // Assert
        val event = capturedEvent()
        assertThat(event.id).isEqualTo("[Settings / Wallet Settings] Button - Add Account")
        assertThat(event.params).containsExactly(
            "Source", "Markets",
            "Shtorka State", model.expectedState,
        )
    }

    private fun provideTestModels() = listOf(
        ShtorkaStateModel(expansion = ShtorkaExpansion.PILL, expectedState = "Collapsed"),
        ShtorkaStateModel(expansion = ShtorkaExpansion.PARTIAL, expectedState = "Half"),
        ShtorkaStateModel(expansion = ShtorkaExpansion.FULL, expectedState = "Full"),
    )

    internal data class ShtorkaStateModel(val expansion: ShtorkaExpansion, val expectedState: String)

    internal data class ProductCardShownModel(val card: ProductCard, val expectedCard: String)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ProductCardShown {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN half open shtorka WHEN product card shown THEN card, state and one-time id reported`(
            model: ProductCardShownModel,
        ) {
            // Arrange
            shtorkaExpansion.value = ShtorkaExpansion.PARTIAL

            // Act
            analytics.onProductCardShown(model.card)

            // Assert
            val event = capturedEvent() as FeedBlocksAnalyticsEvent.ProductCardShown
            assertThat(event.id).isEqualTo("[Markets] Product Card Shown")
            assertThat(event.params).isEqualTo(mapOf("Product Card" to model.expectedCard, "Shtorka State" to "Half"))
            assertThat(event.oneTimeEventId).isEqualTo("Product Card Shown ${model.expectedCard}")
        }

        private fun provideTestModels() = listOf(
            ProductCardShownModel(card = ProductCard.TangemPay, expectedCard = "Tangem Pay"),
            ProductCardShownModel(card = ProductCard.Earn, expectedCard = "Earn"),
            ProductCardShownModel(card = ProductCard.ReferAFriend, expectedCard = "Refer a Friend"),
            ProductCardShownModel(card = ProductCard.Collectibles, expectedCard = "Collectibles"),
            ProductCardShownModel(card = ProductCard.Predict, expectedCard = "Predict"),
        )
    }

    @Test
    fun `GIVEN full shtorka WHEN product card tapped THEN click reported before the card opens`() {
        // Arrange
        val open: () -> Unit = mockk(relaxed = true)

        // Act
        analytics.onProductCardClick(blockKey = "predictions", open = open)

        // Assert
        verifyOrder {
            analyticsEventHandler.send(
                match {
                    it.id == "[Markets] Product Card Clicked" &&
                        it.params == mapOf("Product Card" to "Predict", "Shtorka State" to "Full")
                },
            )
            open()
        }
    }

    @Test
    fun `GIVEN a block that is no product card WHEN tapped THEN it opens without a click event`() {
        // Arrange
        val open: () -> Unit = mockk(relaxed = true)

        // Act
        analytics.onProductCardClick(blockKey = "for_you", open = open)

        // Assert
        verify(exactly = 1) { open() }
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN full shtorka WHEN for you clicked THEN only state reported`() {
        // Act
        analytics.onForYouClicked()

        // Assert
        val event = capturedEvent()
        assertThat(event.event).isEqualTo("For You Clicked")
        assertThat(event.params).containsExactly("Shtorka State", "Full")
    }

    @Test
    fun `GIVEN two cards WHEN shown THEN each carries its own one-time id`() {
        // Act
        analytics.onProductCardShown(ProductCard.Earn)
        analytics.onProductCardShown(ProductCard.TangemPay)

        // Assert
        val ids = capturedEvents().filterIsInstance<FeedBlocksAnalyticsEvent.ProductCardShown>()
            .map { it.oneTimeEventId }
        assertThat(ids).containsExactly("Product Card Shown Earn", "Product Card Shown Tangem Pay")
    }

    private fun capturedEvent(): AnalyticsEvent = capturedEvents().single()

    private fun capturedEvents(): List<AnalyticsEvent> {
        val events = mutableListOf<AnalyticsEvent>()
        verify { analyticsEventHandler.send(capture(events)) }

        return events
    }
}