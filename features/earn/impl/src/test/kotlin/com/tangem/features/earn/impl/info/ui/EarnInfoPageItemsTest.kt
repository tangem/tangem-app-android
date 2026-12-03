package com.tangem.features.earn.impl.info.ui

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.earn.impl.info.ui.state.EarnInfoTab
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test

internal class EarnInfoPageItemsTest {

    @Test
    fun `GIVEN strategy state WHEN build page items THEN balance, chart and strategy without tabs`() {
        // Arrange
        val description = stringReference("Strategy")
        val state = EarnInfoPreviewData.full().copy(
            rewards = null,
            tabs = persistentListOf(),
            strategyDescription = description,
        )

        // Act
        val actual = buildPageItems(state = state, hasChart = true)

        // Assert
        assertThat(actual).containsExactly(PageItem.Balance, PageItem.Chart, PageItem.Strategy(description)).inOrder()
    }

    @Test
    fun `GIVEN sections state WHEN build page items THEN tabs and sections follow the chart`() {
        // Arrange
        val state = EarnInfoPreviewData.full().copy(
            rewards = null,
            tabs = persistentListOf(EarnInfoTab.MyFunds, EarnInfoTab.Details),
        )

        // Act
        val actual = buildPageItems(state = state, hasChart = true)

        // Assert
        assertThat(actual).containsExactly(
            PageItem.Balance,
            PageItem.Chart,
            PageItem.Tabs,
            PageItem.Section(EarnInfoTab.MyFunds),
            PageItem.Section(EarnInfoTab.Details),
        ).inOrder()
    }
}