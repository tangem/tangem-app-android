package com.tangem.grow.datasource.polymarket.data.models

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.core.remote.json.NetworkJsonFactory
import org.junit.jupiter.api.Test

internal class PolymarketPriceHistoryResponseTest {

    private val json = NetworkJsonFactory.create()
    private val moshiAdapter = Moshi.Builder().build().adapter(PolymarketPriceHistoryResponse::class.java)

    @Test
    fun `GIVEN v2 response with numeric prices and pagination WHEN decoded with both codecs THEN precision and flags match`() {
        // Arrange
        val body = """
            {
              "data": [
                {"timestamp": 1796991420, "price": 0.0045, "resolution_seconds": 60},
                {"timestamp": 1796991480, "price": 0.1234567890123456789, "resolution_seconds": 60},
                {"timestamp": 1796991510, "price": 1e-5, "resolution_seconds": 0},
                {"timestamp": 1796991540, "price": null, "resolution_seconds": 60}
              ],
              "pagination": {"limit": 10000, "offset": 0, "has_more": true, "next_cursor": "abc"}
            }
        """.trimIndent()
        val expected = PolymarketPriceHistoryResponse(
            data = listOf(
                PolymarketPriceHistoryResponse.Point(1_796_991_420, "0.0045"),
                PolymarketPriceHistoryResponse.Point(1_796_991_480, "0.1234567890123456789"),
                PolymarketPriceHistoryResponse.Point(1_796_991_510, "1e-5"),
                PolymarketPriceHistoryResponse.Point(1_796_991_540, null),
            ),
            pagination = PolymarketPriceHistoryResponse.Pagination(hasMore = true),
        )

        // Act
        val kotlinxActual = json.decodeFromString<PolymarketPriceHistoryResponse>(body)
        val moshiActual = moshiAdapter.fromJson(body)

        // Assert
        assertThat(kotlinxActual).isEqualTo(expected)
        assertThat(moshiActual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN null or missing data field WHEN decoded with both codecs THEN response stays valid`() {
        // Arrange
        val nullData = """{"data":null}"""
        val emptyObject = "{}"

        // Act
        val kotlinxNull = json.decodeFromString<PolymarketPriceHistoryResponse>(nullData)
        val moshiNull = moshiAdapter.fromJson(nullData)
        val kotlinxEmpty = json.decodeFromString<PolymarketPriceHistoryResponse>(emptyObject)
        val moshiEmpty = moshiAdapter.fromJson(emptyObject)

        // Assert
        val expected = PolymarketPriceHistoryResponse(data = null, pagination = null)
        assertThat(kotlinxNull).isEqualTo(expected)
        assertThat(moshiNull).isEqualTo(expected)
        assertThat(kotlinxEmpty).isEqualTo(expected)
        assertThat(moshiEmpty).isEqualTo(expected)
    }
}