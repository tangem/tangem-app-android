package com.tangem.domain.swap

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SwapProviderGaslessPolicyTest {

    @ParameterizedTest
    @MethodSource("provideModels")
    fun `GIVEN provider id WHEN isRelayedSwapSupported THEN returns expected`(model: IsRelayedSwapSupportedModel) {
        // Act
        val actual = SwapProviderGaslessPolicy.isRelayedSwapSupported(providerId = model.providerId)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class IsRelayedSwapSupportedModel(val providerId: String, val expected: Boolean)

    private fun provideModels() = listOf(
        IsRelayedSwapSupportedModel(providerId = "swapkit", expected = false),
        IsRelayedSwapSupportedModel(providerId = "li-fi", expected = true),
        IsRelayedSwapSupportedModel(providerId = "changelly", expected = true),
    )
}