package com.tangem.features.feed.components.v2.blocks.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class FeedProductCardsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a product block on screen WHEN shown cards resolved THEN its card value reported`(
        model: ProductBlockModel,
    ) {
        // Act
        val shown = shownProductCards(blockKeysOnScreen = setOf(model.blockKey), expansion = ShtorkaExpansion.FULL)

        // Assert
        assertThat(shown.map(ProductCard::value)).containsExactly(model.expectedValue)
    }

    private fun provideTestModels() = listOf(
        ProductBlockModel(blockKey = "tangem_pay", expectedValue = "Tangem Pay"),
        ProductBlockModel(blockKey = "earn", expectedValue = "Earn"),
        ProductBlockModel(blockKey = "predictions", expectedValue = "Predict"),
        ProductBlockModel(blockKey = "collectibles", expectedValue = "Collectibles"),
        ProductBlockModel(blockKey = "referral", expectedValue = "Refer a Friend"),
    )

    internal data class ProductBlockModel(val blockKey: String, val expectedValue: String)

    @Test
    fun `GIVEN only non-product blocks on screen WHEN shown cards resolved THEN none reported`() {
        // Act
        val shown = shownProductCards(
            blockKeysOnScreen = setOf("for_you", "services", "add_account"),
            expansion = ShtorkaExpansion.PARTIAL,
        )

        // Assert
        assertThat(shown).isEmpty()
    }

    @Test
    fun `GIVEN sheet collapsed to pill WHEN shown cards resolved THEN none reported`() {
        // Act
        val shown = shownProductCards(blockKeysOnScreen = setOf("earn", "predictions"), expansion = ShtorkaExpansion.PILL)

        // Assert
        assertThat(shown).isEmpty()
    }

    @Test
    fun `GIVEN several blocks on screen WHEN shown cards resolved THEN only product cards reported`() {
        // Act
        val shown = shownProductCards(
            blockKeysOnScreen = setOf("for_you", "earn", "predictions"),
            expansion = ShtorkaExpansion.PARTIAL,
        )

        // Assert
        assertThat(shown).containsExactly(ProductCard.Earn, ProductCard.Predict)
    }
}