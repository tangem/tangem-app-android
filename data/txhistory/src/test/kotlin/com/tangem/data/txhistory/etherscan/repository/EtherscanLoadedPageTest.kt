package com.tangem.data.txhistory.etherscan.repository

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class EtherscanLoadedPageTest {

    @Test
    fun `GIVEN transactions of several blocks WHEN oldestTimestampSeconds THEN it is the smallest time`() {
        // Arrange
        val page = EtherscanLoadedPage(
            transactions = listOf(transaction(timestampSeconds = 3_000L), transaction(1_000L), transaction(2_000L)),
            nextEndBlock = 10L,
        )

        // Act
        val actual = page.oldestTimestampSeconds

        // Assert
        assertThat(actual).isEqualTo(1_000L)
    }

    @Test
    fun `GIVEN a page without transactions WHEN oldestTimestampSeconds THEN null`() {
        // Arrange
        val page = EtherscanLoadedPage(transactions = emptyList(), nextEndBlock = 10L)

        // Act
        val actual = page.oldestTimestampSeconds

        // Assert
        assertThat(actual).isNull()
    }

    private fun transaction(timestampSeconds: Long) = EtherscanLoadedTransaction(
        hash = "0x$timestampSeconds",
        blockNumber = timestampSeconds / 100,
        timestampSeconds = timestampSeconds,
    )
}