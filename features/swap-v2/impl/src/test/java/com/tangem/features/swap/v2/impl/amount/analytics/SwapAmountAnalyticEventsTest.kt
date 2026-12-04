package com.tangem.features.swap.v2.impl.amount.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class SwapAmountAnalyticEventsTest {

    @Test
    fun `GIVEN a filter type WHEN FilterProvider built THEN id and params match the spec`() {
        // Act
        val actual = SwapAmountAnalyticEvents.FilterProvider(filterType = "DEX")

        // Assert
        assertThat(actual.id).isEqualTo("[Swap] Filter Provider")
        assertThat(actual.params).isEqualTo(mapOf("Type" to "DEX"))
    }
}