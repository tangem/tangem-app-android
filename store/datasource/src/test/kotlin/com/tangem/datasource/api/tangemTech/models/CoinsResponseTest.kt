package com.tangem.datasource.api.tangemTech.models

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.FromJson
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CoinsResponseTest {

    private val adapter = Moshi.Builder()
        .add(TestBigDecimalAdapter())
        .build()
        .adapter(CoinsResponse.Coin.Network::class.java)

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN network json WHEN parsed THEN featured and popular flags are mapped`(model: NetworkFlagsModel) {
        // Act
        val actual = adapter.fromJson(model.json)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        NetworkFlagsModel(
            json = """{ "networkId": "ethereum", "contractAddress": "0xdac1", "decimalCount": 6,
                "exchangeable": true, "featured": true, "popular": false }""",
            expected = network(featured = true, popular = false),
        ),
        NetworkFlagsModel(
            json = """{ "networkId": "ethereum", "contractAddress": "0xdac1", "decimalCount": 6,
                "exchangeable": true, "featured": false, "popular": true }""",
            expected = network(featured = false, popular = true),
        ),
        NetworkFlagsModel(
            json = """{ "networkId": "ethereum", "contractAddress": "0xdac1", "decimalCount": 6,
                "exchangeable": true }""",
            expected = network(featured = false, popular = false),
        ),
    )

    private fun network(featured: Boolean, popular: Boolean) = CoinsResponse.Coin.Network(
        networkId = "ethereum",
        contractAddress = "0xdac1",
        decimalCount = BigDecimal("6"),
        exchangeable = true,
        featured = featured,
        popular = popular,
    )

    data class NetworkFlagsModel(val json: String, val expected: CoinsResponse.Coin.Network)

    private class TestBigDecimalAdapter {
        @FromJson
        fun fromJson(value: String) = BigDecimal(value)

        @ToJson
        fun toJson(value: BigDecimal) = value.toString()
    }
}