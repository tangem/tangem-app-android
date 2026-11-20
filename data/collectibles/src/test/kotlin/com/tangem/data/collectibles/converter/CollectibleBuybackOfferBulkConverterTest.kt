package com.tangem.data.collectibles.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityBulkResponse.Result
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

internal class CollectibleBuybackOfferBulkConverterTest {

    @Test
    fun `GIVEN bulk results WHEN convert THEN only available NFTs get an offer`() {
        // Arrange
        val results = listOf(
            Result(
                nftAddress = "available",
                isAvailable = true,
                amount = 4250,
                expiresAt = "2026-10-16T22:07:59.000Z",
            ),
            Result(nftAddress = "sold", isAvailable = false),
            Result(nftAddress = "unchecked", isAvailable = null),
        )

        // Act
        val actual = CollectibleBuybackOfferBulkConverter.convert(results)

        // Assert
        val expected = mapOf(
            "available" to CollectibleBuybackOffer(
                amount = BigDecimal("42.50"),
                expiresAt = Instant.parse("2026-10-16T22:07:59.000Z"),
            ),
        )
        assertThat(actual).isEqualTo(expected)
    }
}