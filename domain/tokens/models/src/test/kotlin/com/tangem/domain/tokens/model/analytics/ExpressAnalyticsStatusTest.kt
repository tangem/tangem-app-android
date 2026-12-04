package com.tangem.domain.tokens.model.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class ExpressAnalyticsStatusTest {

    @Test
    fun `GIVEN all statuses WHEN read value THEN matches the analytics wire values`() {
        // Act
        val actual = ExpressAnalyticsStatus.entries.associate { it to it.value }

        // Assert
        assertThat(actual).containsExactly(
            ExpressAnalyticsStatus.WaitingTxHash, "Waiting tx hash",
            ExpressAnalyticsStatus.InProgress, "In Progress",
            ExpressAnalyticsStatus.Done, "Done",
            ExpressAnalyticsStatus.Fail, "Fail",
            ExpressAnalyticsStatus.FailTx, "Fail tx",
            ExpressAnalyticsStatus.Unknown, "Unknown",
            ExpressAnalyticsStatus.KYC, "KYC",
            ExpressAnalyticsStatus.Refunded, "Refunded",
            ExpressAnalyticsStatus.Cancelled, "Canceled",
        )
    }
}