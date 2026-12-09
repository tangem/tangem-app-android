package com.tangem.features.foryou.impl.entity

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.ds2.menu.tangemMenuUi
import com.tangem.core.ui.ds2.segmentedcontrol.TangemSegmentedControl
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.foryou.impl.R
import com.tangem.features.foryou.model.ForYouPeriod
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

internal fun forYouPeriodPickerItems(
    selected: ForYouPeriod,
    onClick: (ForYouPeriod) -> Unit,
): ImmutableList<TangemSegmentedControl.Item> = ForYouPeriod.entries.map { period ->
    TangemSegmentedControl.Item(
        id = period.id,
        label = period.title,
        isSelected = period == selected,
        onClick = { onClick(period) },
    )
}.toImmutableList()

internal fun ImmutableList<TangemSegmentedControl.Item>.withSelected(
    period: ForYouPeriod,
): ImmutableList<TangemSegmentedControl.Item> = map { it.copy(isSelected = it.id == period.id) }.toImmutableList()

/**
 * Period dropdown of the portfolio review: a chip showing the [selectedLabel] and the [menu] it opens.
 */
@Immutable
internal data class ForYouPeriodDropdownUM(
    val selectedLabel: TextReference,
    val contentDescription: TextReference,
    val menu: TangemMenu.UiState,
)

internal fun forYouPeriodDropdown(selected: ForYouPeriod, onClick: (ForYouPeriod) -> Unit): ForYouPeriodDropdownUM {
    return ForYouPeriodDropdownUM(
        selectedLabel = selected.dropdownTitle(),
        contentDescription = combinedReference(stringReference(PERIOD_FILTER_NAME), selected.dropdownTitle()),
        menu = tangemMenuUi(isSelectable = true) {
            ForYouPeriod.entries.forEach { period ->
                item(label = period.dropdownTitle(), isSelected = period == selected) { onClick(period) }
            }
        },
    )
}

private fun ForYouPeriod.dropdownTitle(): TextReference = resourceReference(
    when (this) {
        ForYouPeriod.Day -> R.string.for_you_period_24_hours
        ForYouPeriod.Week -> R.string.for_you_period_week
        ForYouPeriod.Month -> R.string.for_you_period_month
    },
)

// TODO localise ([REDACTED_TASK_KEY])
private const val PERIOD_FILTER_NAME = "Period, "

internal fun forYouPeriodFilter(selected: ForYouPeriod, onClick: (ForYouPeriod) -> Unit): ForYouPeriodFilterUM =
    ForYouPeriodFilterUM(
        selected = selected.title,
        options = TangemMenu.UiState(
            entries = ForYouPeriod.entries.map { period ->
                TangemMenu.UiState.Item(
                    label = period.title,
                    isSelected = period == selected,
                    onClick = { onClick(period) },
                )
            }.toImmutableList(),
            isSelectable = true,
        ),
    )