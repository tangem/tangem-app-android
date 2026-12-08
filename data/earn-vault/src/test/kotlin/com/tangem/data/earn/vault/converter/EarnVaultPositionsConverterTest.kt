package com.tangem.data.earn.vault.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.AS_OF
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPosition
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPositionEntry
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionEntryDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionsResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultUnavailableMarketDto
import com.tangem.test.mock.earn.MockEarnVault.createMarket
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class EarnVaultPositionsConverterTest {

    private val converter = EarnVaultPositionsConverter()

    @Test
    fun `GIVEN eth market with 18 decimals WHEN convert THEN amounts are in ether`() {
        // Arrange
        val response = EarnVaultPositionsResponse(
            items = listOf(
                createPositionEntry(
                    balance = "1000000000000000000",
                    pendingWithdraw = "500000000000000000",
                    earned = "1",
                    wrappedOwed = "0",
                    unitsLockedUntil = "2026-11-24T00:00:00Z",
                ),
            ),
        )

        // Act
        val actual = converter.convert(EarnVaultPositionsConverter.Input(response, listOf(createMarket())))

        // Assert
        val expected = EarnVaultPositions(
            items = listOf(
                EarnVaultPosition(
                    marketId = EarnVaultMarketId(vaultId = "gteth", networkId = "ethereum"),
                    balance = BigDecimal("1.000000000000000000"),
                    pendingWithdraw = BigDecimal("0.500000000000000000"),
                    earned = BigDecimal("0.000000000000000001"),
                    wrappedOwed = BigDecimal("0E-18"),
                    unitsLockedUntil = Instant.parse("2026-11-24T00:00:00Z"),
                    asOf = Instant.parse(AS_OF),
                    isStale = false,
                    isEarnedStale = false,
                ),
            ),
            unavailable = emptySet(),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN usdc market with 6 decimals WHEN convert THEN 1500000 becomes 1_5`() {
        // Arrange
        val market = createMarket(vaultId = "gtusdc", contractAddress = "0xusdc", decimals = 6)
        val response = EarnVaultPositionsResponse(
            items = listOf(createPositionEntry(vaultId = "gtusdc", balance = "1500000")),
        )

        // Act
        val actual = converter.convert(EarnVaultPositionsConverter.Input(response, listOf(market)))

        // Assert
        val expected = createPosition(vaultId = "gtusdc", zero = BigDecimal("0E-6"))
            .copy(balance = BigDecimal("1.500000"))
        assertThat(actual).isEqualTo(EarnVaultPositions(items = listOf(expected), unavailable = emptySet()))
    }

    @Test
    fun `GIVEN unavailable markets WHEN convert THEN set of market ids`() {
        // Arrange
        val response = EarnVaultPositionsResponse(
            items = emptyList(),
            unavailable = listOf(EarnVaultUnavailableMarketDto(vaultId = "gteth", network = "ethereum")),
        )

        // Act
        val actual = converter.convert(EarnVaultPositionsConverter.Input(response, listOf(createMarket())))

        // Assert
        assertThat(actual).isEqualTo(
            EarnVaultPositions(
                items = emptyList(),
                unavailable = setOf(EarnVaultMarketId(vaultId = "gteth", networkId = "ethereum")),
            ),
        )
    }

    @Test
    fun `GIVEN earnedStale WHEN convert THEN isEarnedStale true`() {
        // Arrange
        val response = EarnVaultPositionsResponse(items = listOf(createPositionEntry(isEarnedStale = true)))

        // Act
        val actual = converter.convert(EarnVaultPositionsConverter.Input(response, listOf(createMarket())))

        // Assert
        val expected = createPosition().copy(isEarnedStale = true)
        assertThat(actual).isEqualTo(EarnVaultPositions(items = listOf(expected), unavailable = emptySet()))
    }

    @Test
    fun `GIVEN position of unknown market WHEN convert THEN it is unavailable and others kept`() {
        // Arrange
        val response = EarnVaultPositionsResponse(
            items = listOf(createPositionEntry(vaultId = "new"), createPositionEntry(vaultId = "gteth")),
        )

        // Act
        val actual = converter.convert(EarnVaultPositionsConverter.Input(response, listOf(createMarket())))

        // Assert
        val expected = EarnVaultPositions(
            items = listOf(createPosition()),
            unavailable = setOf(EarnVaultMarketId(vaultId = "new", networkId = "ethereum")),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN malformed amount WHEN convert THEN it is unavailable and others kept`() {
        // Arrange
        val markets = listOf(createMarket(), createMarket(vaultId = "second"))
        val response = EarnVaultPositionsResponse(
            items = listOf(createPositionEntry(balance = "1.5"), createPositionEntry(vaultId = "second")),
        )

        // Act
        val actual = converter.convert(EarnVaultPositionsConverter.Input(response, markets))

        // Assert
        val expected = EarnVaultPositions(
            items = listOf(createPosition(vaultId = "second")),
            unavailable = setOf(EarnVaultMarketId(vaultId = "gteth", networkId = "ethereum")),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN malformed position with its market WHEN convert THEN market is unavailable and others kept`() {
        // Arrange
        val markets = listOf(createMarket(), createMarket(vaultId = "second"))
        val response = EarnVaultPositionsResponse(
            items = listOf(
                EarnVaultPositionEntryDto.Malformed(
                    market = EarnVaultUnavailableMarketDto(vaultId = "gteth", network = "ethereum"),
                ),
                createPositionEntry(vaultId = "second"),
            ),
        )

        // Act
        val actual = converter.convert(EarnVaultPositionsConverter.Input(response, markets))

        // Assert
        val expected = EarnVaultPositions(
            items = listOf(createPosition(vaultId = "second")),
            unavailable = setOf(EarnVaultMarketId(vaultId = "gteth", networkId = "ethereum")),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN malformed position without a market WHEN convert THEN it is dropped and others kept`() {
        // Arrange
        val response = EarnVaultPositionsResponse(
            items = listOf(EarnVaultPositionEntryDto.Malformed(market = null), createPositionEntry()),
        )

        // Act
        val actual = converter.convert(EarnVaultPositionsConverter.Input(response, listOf(createMarket())))

        // Assert
        assertThat(actual).isEqualTo(EarnVaultPositions(items = listOf(createPosition()), unavailable = emptySet()))
    }
}