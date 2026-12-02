package com.tangem.grow.datasource.polymarket

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import retrofit2.http.Header

internal class PolymarketApiWalletIdTest {

    @Test
    fun `GIVEN wallet status lookup by wallet id WHEN read parameters THEN the wallet id travels only in the header`() {
        // Arrange
        val method = PolymarketApi::class.java.declaredMethods.single { it.name == "getWalletStatusByWalletId" }

        // Act
        val annotations = method.parameterAnnotations.flatMap { it.toList() }

        // Assert
        assertThat(annotations).hasSize(1)
        assertThat((annotations.single() as Header).value).isEqualTo("wallet-id")
    }
}