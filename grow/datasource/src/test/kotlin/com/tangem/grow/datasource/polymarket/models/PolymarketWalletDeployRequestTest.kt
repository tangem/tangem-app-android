package com.tangem.grow.datasource.polymarket.models

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import org.junit.jupiter.api.Test

internal class PolymarketWalletDeployRequestTest {

    private val adapter = Moshi.Builder().build().adapter(PolymarketWalletDeployRequest::class.java)

    @Test
    fun `GIVEN deploy request WHEN encoded THEN body carries only the owner and deposit wallet addresses`() {
        // Arrange
        val request = PolymarketWalletDeployRequest(
            ownerAddress = "0xabc0000000000000000000000000000000000001",
            depositWalletAddress = "0xdef0000000000000000000000000000000000002",
        )

        // Act
        val actual = adapter.toJson(request)

        // Assert
        assertThat(actual).isEqualTo(
            """{"ownerAddress":"0xabc0000000000000000000000000000000000001",""" +
                """"depositWalletAddress":"0xdef0000000000000000000000000000000000002"}""",
        )
    }
}