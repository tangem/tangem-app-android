package com.tangem.domain.appsflyer

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AppsFlyerScreenLinkTest {

    @ParameterizedTest
    @ProvideTestModels
    fun parse(model: ParseModel) {
        // Act
        val actual = AppsFlyerScreenLink.parse(model.deepLinkValue)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels(): List<ParseModel> = listOf(
        ParseModel(
            deepLinkValue = "tangem://token_chart?token_id=anthropic-ondo-tokenized-stock",
            expected = "tangem://token_chart?token_id=anthropic-ondo-tokenized-stock",
        ),
        ParseModel(
            deepLinkValue = "tangem://token_exchanges?token_id=anthropic-ondo-tokenized-stock",
            expected = "tangem://token_exchanges?token_id=anthropic-ondo-tokenized-stock",
        ),
        ParseModel(
            deepLinkValue = "tangem://markets?order=trending&interval=24h",
            expected = "tangem://markets?order=trending&interval=24h",
        ),
        ParseModel(deepLinkValue = "tangem://news", expected = "tangem://news"),
        ParseModel(deepLinkValue = "tangem://news?", expected = "tangem://news?"),
        ParseModel(
            deepLinkValue = "TANGEM://TOKEN_CHART?token_id=AbC",
            expected = "tangem://token_chart?token_id=AbC",
        ),
        ParseModel(deepLinkValue = "Tangem://Markets", expected = "tangem://markets"),
        ParseModel(
            deepLinkValue = "tangem://token_chart?token_id=a%20b&section=news",
            expected = "tangem://token_chart?token_id=a%20b&section=news",
        ),
        ParseModel(deepLinkValue = "tangem://swap", expected = null),
        ParseModel(deepLinkValue = "tangem://onboard-visa", expected = null),
        ParseModel(deepLinkValue = "tangem://predictions", expected = null),
        ParseModel(deepLinkValue = "tangem://token_chart_evil?token_id=x", expected = null),
        ParseModel(deepLinkValue = "https://tangem.com", expected = null),
        ParseModel(deepLinkValue = "https://markets", expected = null),
        ParseModel(deepLinkValue = "wc:markets", expected = null),
        ParseModel(deepLinkValue = "tangem:markets", expected = null),
        ParseModel(deepLinkValue = "tangem:///markets", expected = null),
        ParseModel(deepLinkValue = "tangem://token_chart/x?token_id=x", expected = null),
        ParseModel(deepLinkValue = "tangem://token_chart/../swap", expected = null),
        ParseModel(deepLinkValue = "tangem://markets/", expected = null),
        ParseModel(deepLinkValue = "tangem://markets:80", expected = null),
        ParseModel(deepLinkValue = "tangem://markets:", expected = null),
        ParseModel(deepLinkValue = "tangem://user@markets", expected = null),
        ParseModel(deepLinkValue = "tangem://markets@evil", expected = null),
        ParseModel(deepLinkValue = "tangem://news#x", expected = null),
        ParseModel(deepLinkValue = "tangem://news?category_id=5#x", expected = null),
        ParseModel(deepLinkValue = "tangem://news.", expected = null),
        ParseModel(deepLinkValue = "tangem://news%2Fx", expected = null),
        ParseModel(deepLinkValue = "tangem://news\\x", expected = null),
        ParseModel(deepLinkValue = "tangem://news?category_id=5 x", expected = null),
        ParseModel(deepLinkValue = " tangem://news", expected = null),
        ParseModel(deepLinkValue = "tangem://news\n", expected = null),
        ParseModel(deepLinkValue = "tangem://", expected = null),
        ParseModel(deepLinkValue = "markets", expected = null),
        ParseModel(deepLinkValue = "", expected = null),
        ParseModel(deepLinkValue = null, expected = null),
    )

    internal data class ParseModel(val deepLinkValue: String?, val expected: String?)
}