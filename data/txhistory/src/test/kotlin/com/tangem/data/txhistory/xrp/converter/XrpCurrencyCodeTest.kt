package com.tangem.data.txhistory.xrp.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class XrpCurrencyCodeTest {

    @ParameterizedTest
    @ProvideTestModels
    fun symbolOf(model: SymbolModel) {
        // Act
        val actual = XrpCurrencyCode.symbolOf(model.code)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN a code and an issuer WHEN contractOf THEN the contract is written as the SDK writes it`() {
        // Act
        val actual = XrpCurrencyCode.contractOf("USD", "rsoLo2S1kiGeCcn6hCUXVrCpGMWLrRrLZz")

        // Assert
        assertThat(actual).isEqualTo("USD.rsoLo2S1kiGeCcn6hCUXVrCpGMWLrRrLZz")
    }

    data class SymbolModel(val code: String, val expected: String)

    private fun provideTestModels() = listOf(
        SymbolModel(code = "USD", expected = "USD"),
        SymbolModel(code = "524C555344000000000000000000000000000000", expected = "RLUSD"),
        SymbolModel(code = "524c555344000000000000000000000000000000", expected = "RLUSD"),
        SymbolModel(code = "4245415200000000000000000000000000000000", expected = "BEAR"),
        SymbolModel(
            code = "03ABD16B34F83DF0744EADF354B6FFBA8264711E",
            expected = "03ABD16B34F83DF0744EADF354B6FFBA8264711E",
        ),
        SymbolModel(code = "0000000000000000000000000000000000000000", expected = "0000000000000000000000000000000000000000"),
        SymbolModel(code = "52GG555344000000000000000000000000000000", expected = "52GG555344000000000000000000000000000000"),
    )
}