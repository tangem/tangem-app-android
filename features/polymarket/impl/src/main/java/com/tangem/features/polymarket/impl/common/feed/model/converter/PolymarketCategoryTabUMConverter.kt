package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketCategoryTabUM
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * Converts the loaded categories into the tab band of the Discovery feed.
 *
 * @property onCategoryClick called with the id of the tapped category
 */
internal class PolymarketCategoryTabUMConverter(
    private val onCategoryClick: (Int) -> Unit,
) : Converter<PolymarketCategoryTabUMConverter.Input, ImmutableList<PolymarketCategoryTabUM>> {

    override fun convert(value: Input): ImmutableList<PolymarketCategoryTabUM> = value.categories
        .map { category ->
            PolymarketCategoryTabUM(
                id = category.id,
                label = stringReference(category.label),
                icon = category.icon.takeIf { value.shouldShowIcons },
                isSelected = category.id == value.selectedCategoryId,
                onClick = { onCategoryClick(category.id) },
            )
        }
        .toImmutableList()

    /** @param hasAllTab `false` lists the subcategories alone, without the tab that shows the whole [parent] */
    fun subcategories(
        parent: PolymarketCategory,
        selectedId: Int?,
        hasAllTab: Boolean = true,
    ): ImmutableList<PolymarketCategoryTabUM> {
        if (parent.subcategories.isEmpty()) return emptyList<PolymarketCategoryTabUM>().toImmutableList()
        val children = convert(Input(parent.subcategories, selectedId, shouldShowIcons = false))
        if (!hasAllTab) return children
        val all = PolymarketCategoryTabUM(
            id = parent.id,
            label = resourceReference(R.string.common_all),
            icon = null,
            isSelected = selectedId == null,
            onClick = { onCategoryClick(parent.id) },
        )
        return (listOf(all) + children).toImmutableList()
    }

    /**
     * @property categories categories in the order the backend serves them
     * @property selectedCategoryId id of the category the feed is filtered by, `null` while there is none to select
     */
    data class Input(
        val categories: List<PolymarketCategory>,
        val selectedCategoryId: Int?,
        val shouldShowIcons: Boolean = true,
    )
}

/**
 * Crypto is browsed by its subcategories alone: one of them is always selected, on the main screen as well, and
 * there is no tab for the whole category. The categories answer has no sign of that, hence the icon key.
 */
internal fun PolymarketCategory.isBrowsedBySubcategories(isCryptoUpDownEnabled: Boolean): Boolean =
    isCryptoUpDownEnabled && icon == PolymarketCategoryIcon.CRYPTO && subcategories.isNotEmpty()