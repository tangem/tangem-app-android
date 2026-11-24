package com.tangem.domain.feedback.models

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class SupportChatSwapInfoTest {

    @Test
    fun `GIVEN swap info WHEN converted to string THEN no swap data is included`() {
        // Arrange
        val info = SupportChatSwapInfo(
            swapId = "swap-1",
            details = "Provider: provider-x",
            route = "From: ETH / ethereum / native",
            amounts = "From amount: 1.5 (decimals 18)",
            hashes = "Payin hash: 0xPAYIN",
            addresses = "Payout address: bc1-payout",
        )

        // Act
        val actual = info.toString()

        // Assert
        assertThat(actual).isEqualTo("SupportChatSwapInfo(redacted)")
    }
}