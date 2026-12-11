package com.tangem.features.earn.vault.impl.product

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class VaultTextsTest {

    private val currencies = MockCryptoCurrencyFactory()

    @Nested
    inner class VaultSubtitle {

        @Test
        fun `GIVEN coin named as its network WHEN vaultSubtitle THEN held in Mainnet`() {
            // Arrange
            val coin = currencies.createCoin(Blockchain.Ethereum)

            // Act
            val actual = VaultTexts.vaultSubtitle(coin)

            // Assert
            assertThat(actual).isEqualTo(
                resourceReference(R.string.earn_vault_info_subtitle, wrappedList(coin.name, "Mainnet")),
            )
        }

        @Test
        fun `GIVEN coin of another network WHEN vaultSubtitle THEN held in its network`() {
            // Arrange
            val coin = currencies.createCoin(Blockchain.Arbitrum).copy(name = "Ethereum")

            // Act
            val actual = VaultTexts.vaultSubtitle(coin)

            // Assert
            assertThat(actual).isEqualTo(
                resourceReference(R.string.earn_vault_info_subtitle, wrappedList("Ethereum", coin.network.name)),
            )
        }

        @Test
        fun `GIVEN token WHEN vaultSubtitle THEN held in its network`() {
            // Arrange
            val token = currencies.createToken(Blockchain.Ethereum)

            // Act
            val actual = VaultTexts.vaultSubtitle(token)

            // Assert
            assertThat(actual).isEqualTo(
                resourceReference(R.string.earn_vault_info_subtitle, wrappedList(token.name, token.network.name)),
            )
        }
    }
}