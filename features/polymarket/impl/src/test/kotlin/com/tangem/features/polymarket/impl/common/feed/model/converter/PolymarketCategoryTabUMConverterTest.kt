package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketCategoryTabUMConverterTest {

    private val clickedCategories = mutableListOf<Int>()

    private val converter = PolymarketCategoryTabUMConverter(onCategoryClick = { clickedCategories += it })

    // The class is PER_CLASS, so the recorded clicks would leak between tests.
    @BeforeEach
    fun resetRecordedClicks() {
        clickedCategories.clear()
    }

    @Test
    fun `GIVEN categories WHEN convert THEN a tab per category keeps the backend order`() {
        // Act
        val actual = converter.convert(input(selectedCategoryId = 1))

        // Assert
        assertThat(actual.map { it.id to it.label })
            .containsExactly(1 to stringReference("Trending"), 2 to stringReference("Sport"))
            .inOrder()
    }

    @Test
    fun `GIVEN categories with and without an icon WHEN convert THEN each tab keeps its category icon`() {
        // Act
        val actual = converter.convert(input(selectedCategoryId = 1))

        // Assert
        assertThat(actual.map { it.id to it.icon })
            .containsExactly(1 to PolymarketCategoryIcon.TRENDING, 2 to null)
            .inOrder()
    }

    @Test
    fun `GIVEN a selected category WHEN convert THEN only its tab is selected`() {
        // Act
        val actual = converter.convert(input(selectedCategoryId = 2))

        // Assert
        assertThat(actual.map { it.id to it.isSelected })
            .containsExactly(1 to false, 2 to true)
            .inOrder()
    }

    @Test
    fun `GIVEN an unfiltered feed WHEN convert THEN no tab is selected`() {
        // Act
        val actual = converter.convert(input(selectedCategoryId = null))

        // Assert
        assertThat(actual.map { it.isSelected }).containsExactly(false, false)
    }

    @Test
    fun `GIVEN no categories WHEN convert THEN there are no tabs`() {
        // Act
        val actual = converter.convert(
            PolymarketCategoryTabUMConverter.Input(categories = emptyList(), selectedCategoryId = null),
        )

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN tabs WHEN one is clicked THEN its category id is reported`() {
        // Arrange
        val tabs = converter.convert(input(selectedCategoryId = 1))

        // Act
        tabs.single { it.id == 2 }.onClick()

        // Assert
        assertThat(clickedCategories).containsExactly(2)
    }

    @Test
    fun `GIVEN subcategory tabs WHEN converted without icons THEN only labels are shown`() {
        // Act
        val actual = converter.convert(input(selectedCategoryId = 1).copy(shouldShowIcons = false))

        // Assert
        assertThat(actual.map { it.icon }).containsExactly(null, null)
    }

    @Test
    fun `GIVEN a parent with subcategories WHEN subcategories THEN All leads them and stands for the parent`() {
        // Act
        val actual = converter.subcategories(parent = parent(), selectedId = null)
        actual.first().onClick()

        // Assert
        assertThat(actual.map { it.id to it.label }).containsExactly(
            9 to resourceReference(R.string.common_all),
            27 to stringReference("Up/Down"),
            28 to stringReference("Above/Below"),
        ).inOrder()
        assertThat(actual.map { it.isSelected }).containsExactly(true, false, false).inOrder()
        assertThat(clickedCategories).containsExactly(9)
    }

    @Test
    fun `GIVEN no All tab asked WHEN subcategories THEN only the subcategories are listed`() {
        // Act
        val actual = converter.subcategories(parent = parent(), selectedId = 28, hasAllTab = false)
        actual.first().onClick()

        // Assert
        assertThat(actual.map { it.id }).containsExactly(27, 28).inOrder()
        assertThat(actual.map { it.isSelected }).containsExactly(false, true).inOrder()
        assertThat(clickedCategories).containsExactly(27)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun isBrowsedBySubcategories(model: BrowsingModel) {
        // Act
        val actual = model.category.isBrowsedBySubcategories(isCryptoUpDownEnabled = model.isCryptoUpDownEnabled)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        BrowsingModel(category = parent(), isCryptoUpDownEnabled = true, expected = true),
        BrowsingModel(category = parent(), isCryptoUpDownEnabled = false, expected = false),
        BrowsingModel(category = parent().copy(subcategories = emptyList()), isCryptoUpDownEnabled = true, expected = false),
        BrowsingModel(
            category = parent().copy(icon = PolymarketCategoryIcon.SPORTS),
            isCryptoUpDownEnabled = true,
            expected = false,
        ),
        BrowsingModel(category = parent().copy(icon = null), isCryptoUpDownEnabled = true, expected = false),
    )

    private fun parent() = PolymarketCategory(
        id = 9,
        label = "Crypto",
        icon = PolymarketCategoryIcon.CRYPTO,
        subcategories = listOf(
            PolymarketCategory(id = 27, label = "Up/Down", icon = null),
            PolymarketCategory(id = 28, label = "Above/Below", icon = null),
        ),
    )

    data class BrowsingModel(val category: PolymarketCategory, val isCryptoUpDownEnabled: Boolean, val expected: Boolean)

    private fun input(selectedCategoryId: Int?) = PolymarketCategoryTabUMConverter.Input(
        categories = listOf(
            PolymarketCategory(id = 1, label = "Trending", icon = PolymarketCategoryIcon.TRENDING),
            PolymarketCategory(id = 2, label = "Sport", icon = null),
        ),
        selectedCategoryId = selectedCategoryId,
    )
}