package com.tangem.data.polymarket.converter

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.domain.polymarket.model.PolymarketPricePoint
import com.tangem.grow.datasource.polymarket.data.models.PolymarketPriceHistoryResponse
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class PolymarketPriceHistoryConverterTest {

    private val adapter = Moshi.Builder().build().adapter(PolymarketPriceHistoryResponse::class.java)
    private val json = NetworkJsonFactory.create()

    @Test
    fun `GIVEN unsorted wire points WHEN converted THEN UTC milliseconds and exact probabilities are sorted`() {
        // Arrange
        val wire = """
            {"data":[
              {"timestamp":1787000300,"price":0.1234567890123456789,"resolution_seconds":60},
              {"timestamp":1787000100,"price":"0.25","resolution_seconds":60},
              {"timestamp":1787000150,"price":1e-5,"resolution_seconds":0},
              {"timestamp":1787000200,"price":0.75,"resolution_seconds":60}
            ],"pagination":{"limit":10000,"offset":0,"has_more":false,"next_cursor":null}}
        """.trimIndent()
        val moshiResponse = requireNotNull(adapter.fromJson(wire))
        val kotlinxResponse = json.decodeFromString<PolymarketPriceHistoryResponse>(wire)

        // Act
        val moshiActual = PolymarketPriceHistoryConverter.convert(moshiResponse)
        val kotlinxActual = PolymarketPriceHistoryConverter.convert(kotlinxResponse)

        // Assert
        val expected = listOf(
            PolymarketPricePoint(1_787_000_100_000, BigDecimal("0.25")),
            PolymarketPricePoint(1_787_000_150_000, BigDecimal("1e-5")),
            PolymarketPricePoint(1_787_000_200_000, BigDecimal("0.75")),
            PolymarketPricePoint(1_787_000_300_000, BigDecimal("0.1234567890123456789")),
        )
        assertThat(moshiActual).isEqualTo(expected)
        assertThat(kotlinxActual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN duplicate timestamps WHEN converted THEN the last valid probability wins`() {
        // Arrange
        val response = PolymarketPriceHistoryResponse(
            listOf(point(price = "0.25"), point(price = "0.75"), point(price = "2")),
        )

        // Act
        val actual = PolymarketPriceHistoryConverter.convert(response)

        // Assert
        assertThat(actual).containsExactly(PolymarketPricePoint(1_000, BigDecimal("0.75")))
    }

    @Test
    fun `GIVEN invalid points and valid boundaries WHEN converted THEN only real zero and one survive`() {
        // Arrange
        val wire = """
            {"data":[
              {"timestamp":1,"price":0}, {"timestamp":2,"price":1}, {"timestamp":3,"price":-0.01},
              {"timestamp":4,"price":1.01}, {"timestamp":5,"price":"NaN"}, {"timestamp":6,"price":"Infinity"},
              {"timestamp":7,"price":null}, {"timestamp":8}, {"price":0.5},
              {"timestamp":-1,"price":0.5}, {"timestamp":9223372036854775807,"price":0.5}
            ]}
        """.trimIndent()
        val moshiResponse = requireNotNull(adapter.fromJson(wire))
        val kotlinxResponse = json.decodeFromString<PolymarketPriceHistoryResponse>(wire)

        // Act
        val moshiActual = PolymarketPriceHistoryConverter.convert(moshiResponse)
        val kotlinxActual = PolymarketPriceHistoryConverter.convert(kotlinxResponse)

        // Assert
        val expected = listOf(
            PolymarketPricePoint(1_000, BigDecimal.ZERO),
            PolymarketPricePoint(2_000, BigDecimal.ONE),
        )
        assertThat(moshiActual).isEqualTo(expected)
        assertThat(kotlinxActual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN empty or null history WHEN converted THEN no synthetic points are created`() {
        // Arrange
        val empty = PolymarketPriceHistoryResponse(emptyList())
        val nullDataMoshi = requireNotNull(adapter.fromJson("""{"data":null}"""))
        val nullDataKotlinx = json.decodeFromString<PolymarketPriceHistoryResponse>("""{"data":null}""")
        val missingDataMoshi = requireNotNull(adapter.fromJson("{}"))
        val missingDataKotlinx = json.decodeFromString<PolymarketPriceHistoryResponse>("{}")

        // Act
        val results = listOf(
            empty,
            nullDataMoshi,
            nullDataKotlinx,
            missingDataMoshi,
            missingDataKotlinx,
        ).map(PolymarketPriceHistoryConverter::convert)

        // Assert
        results.forEach { assertThat(it).isEmpty() }
    }

    private fun point(seconds: Long = 1, price: String = "0.5") = PolymarketPriceHistoryResponse.Point(seconds, price)
}