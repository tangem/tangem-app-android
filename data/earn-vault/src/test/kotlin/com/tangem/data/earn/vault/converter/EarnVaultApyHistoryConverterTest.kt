package com.tangem.data.earn.vault.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPoint
import com.tangem.grow.datasource.earnvault.models.EarnVaultApyHistoryResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultApyPointDto
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class EarnVaultApyHistoryConverterTest {

    private val converter = EarnVaultApyHistoryConverter()

    @Test
    fun `GIVEN contract timestamps WHEN convert THEN UTC dates oldest first`() {
        // Arrange
        val response = EarnVaultApyHistoryResponse(
            points = listOf(
                EarnVaultApyPointDto(date = "2026-11-01T00:00:00.000Z", apy = BigDecimal("0.05")),
                EarnVaultApyPointDto(date = "2026-11-02T00:00:00.000Z", apy = BigDecimal("0.06")),
            ),
            averageApy = BigDecimal("0.055"),
            asOf = "2026-11-23T10:00:00Z",
            isStale = false,
        )

        // Act
        val actual = converter.convert(response)

        // Assert
        val expected = EarnVaultApyHistory(
            points = listOf(
                EarnVaultApyPoint(date = LocalDate(2026, 11, 1), apy = BigDecimal("0.05")),
                EarnVaultApyPoint(date = LocalDate(2026, 11, 2), apy = BigDecimal("0.06")),
            ),
            averageApy = BigDecimal("0.055"),
            asOf = Instant.parse("2026-11-23T10:00:00Z"),
            isStale = false,
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN empty points and null average WHEN convert THEN empty history with null average`() {
        // Arrange
        val response = EarnVaultApyHistoryResponse(
            points = emptyList(),
            averageApy = null,
            asOf = "2026-11-23T10:00:00Z",
            isStale = true,
        )

        // Act
        val actual = converter.convert(response)

        // Assert
        val expected = EarnVaultApyHistory(
            points = emptyList(),
            averageApy = null,
            asOf = Instant.parse("2026-11-23T10:00:00Z"),
            isStale = true,
        )
        assertThat(actual).isEqualTo(expected)
    }
}