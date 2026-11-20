package com.tangem.grow.datasource.collectibles.models.response

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import kotlinx.serialization.SerializationException
import org.junit.jupiter.api.Test

internal class BuybackAvailabilityBulkResponseTest {

    private val json = NetworkJsonFactory.create()

    @Test
    fun `GIVEN the backend response WHEN decoded THEN every availability is read`() {
        // Arrange
        val body = """
            {
              "buybackAvailabilities": [
                {
                  "nftAddress": "2MYKXh5daQVM8iFLBXhs44hsGnwG2AZLqTqErXzHSg7Q",
                  "buybackAvailable": true,
                  "buybackAmount": 2465,
                  "buybackExpiresAt": "2026-11-23T11:19:18.373Z"
                }
              ]
            }
        """.trimIndent()

        // Act
        val actual = json.decodeFromString<BuybackAvailabilityBulkResponse>(body)

        // Assert
        val expected = BuybackAvailabilityBulkResponse(
            results = listOf(
                BuybackAvailabilityBulkResponse.Result(
                    nftAddress = "2MYKXh5daQVM8iFLBXhs44hsGnwG2AZLqTqErXzHSg7Q",
                    isAvailable = true,
                    amount = 2465,
                    expiresAt = "2026-11-23T11:19:18.373Z",
                ),
            ),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN a body without the availabilities WHEN decoded THEN serialization fails`() {
        // Act
        val actual = runCatching { json.decodeFromString<BuybackAvailabilityBulkResponse>("""{"results":[]}""") }
            .exceptionOrNull()

        // Assert
        assertThat(actual).isInstanceOf(SerializationException::class.java)
    }
}