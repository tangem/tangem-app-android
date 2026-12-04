package com.tangem.feature.swap.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class SwapEventsFilterProviderTest {

    @Test
    fun `GIVEN a filter type WHEN FilterProvider built THEN id and params match the spec`() {
        // Act
        val actual = SwapEvents.FilterProvider(filterType = "CEX")

        // Assert
        assertThat(actual.id).isEqualTo("[Swap] Filter Provider")
        assertThat(actual.params).isEqualTo(mapOf("Type" to "CEX"))
    }
}