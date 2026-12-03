package com.tangem.grow.datasource.polymarket.models

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.network.assertDecodesLikeMoshi
import com.tangem.test.core.network.assertEncodesLikeMoshi
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class PolymarketOwnedSharesModelsTest {

    @Test
    fun `GIVEN a recorded DEV answer WHEN decode THEN numeric shares and prices are read exactly`() {
        // Arrange
        val payload = """
            {"markets":[{"conditionId":"0x75","outcomes":[{"assetId":"2000","outcomeIndex":0,"shares":22.3279,
            "avgPrice":0.233,"curPrice":0.072}]}],"dataFetchedAt":"2026-12-02T11:21:21.48Z"}
        """.trimIndent()

        // Act
        val actual = assertDecodesLikeMoshi<PolymarketOwnedSharesResponse>(payload = payload)

        // Assert
        assertThat(actual).isEqualTo(
            PolymarketOwnedSharesResponse(
                markets = listOf(
                    PolymarketOwnedSharesMarketDto(
                        conditionId = "0x75",
                        outcomes = listOf(
                            PolymarketOwnedSharesOutcomeDto(
                                assetId = "2000",
                                shares = BigDecimal("22.3279"),
                                avgPrice = BigDecimal("0.233"),
                                curPrice = BigDecimal("0.072"),
                            ),
                        ),
                    ),
                ),
                dataFetchedAt = "2026-12-02T11:21:21.48Z",
            ),
        )
    }

    @Test
    fun `GIVEN string amounts without prices WHEN decode THEN prices are null`() {
        // Arrange
        val payload = """{"markets":[{"conditionId":"0x75","outcomes":[{"assetId":"2000","shares":"1.5"}]}]}"""

        // Act
        val actual = assertDecodesLikeMoshi<PolymarketOwnedSharesResponse>(payload = payload)

        // Assert
        assertThat(actual.markets.single().outcomes.single())
            .isEqualTo(PolymarketOwnedSharesOutcomeDto(assetId = "2000", shares = BigDecimal("1.5")))
        assertThat(actual.dataFetchedAt).isNull()
    }

    @Test
    fun `GIVEN a request WHEN encode THEN kotlinx writes the Moshi body`() {
        assertEncodesLikeMoshi(
            PolymarketOwnedSharesRequest(depositWalletAddress = "0xdw", conditionIds = listOf("0x75")),
        )
    }
}