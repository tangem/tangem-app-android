package com.tangem.grow.datasource.polymarket.models

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketConfigurationResponseTest {

    private val adapter = Moshi.Builder().build().adapter(PolymarketConfigurationResponse::class.java)

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN configuration JSON WHEN decoded THEN builderCode and chainlinkApiKey match`(model: DecodeModel) {
        // Act
        val actual = adapter.fromJson(model.json)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class DecodeModel(
        val json: String,
        val expected: PolymarketConfigurationResponse,
    )

    private fun provideTestModels() = listOf(
        DecodeModel(
            json = """{"builderCode":"0x01","chainlinkApiKey":"cl-key-123"}""",
            expected = PolymarketConfigurationResponse(builderCode = "0x01", chainlinkApiKey = "cl-key-123"),
        ),
        DecodeModel(
            json = """{"builderCode":"0x01","chainlinkApiKey":null}""",
            expected = PolymarketConfigurationResponse(builderCode = "0x01", chainlinkApiKey = null),
        ),
        DecodeModel(
            json = """{"builderCode":"0x01"}""",
            expected = PolymarketConfigurationResponse(builderCode = "0x01", chainlinkApiKey = null),
        ),
    )
}