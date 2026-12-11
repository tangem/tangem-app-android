package com.tangem.data.txhistory.repository

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.ReserveAmountProvider
import com.tangem.blockchain.common.WalletManager
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class DefaultNetworkReserveProviderTest {

    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val network = MockCryptoCurrencyFactory().createCoin(Blockchain.XRP).network

    private val provider = DefaultNetworkReserveProvider(walletManagersFacade)

    @Test
    fun `GIVEN wallet manager that knows the reserve WHEN reserveOf THEN its reserve`() = runTest {
        // Arrange
        val walletManager = mockk<WalletManager>(moreInterfaces = arrayOf(ReserveAmountProvider::class))
        every { (walletManager as ReserveAmountProvider).getReserveAmount() } returns BigDecimal("1")
        coEvery { walletManagersFacade.getOrCreateWalletManager(USER_WALLET_ID, network) } returns walletManager

        // Act
        val actual = provider.reserveOf(USER_WALLET_ID, network)

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("1"))
    }

    @Test
    fun `GIVEN wallet manager that has no reserve WHEN reserveOf THEN null`() = runTest {
        // Arrange
        val walletManager: WalletManager = mockk()
        coEvery { walletManagersFacade.getOrCreateWalletManager(USER_WALLET_ID, network) } returns walletManager

        // Act
        val actual = provider.reserveOf(USER_WALLET_ID, network)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN no wallet manager for the network WHEN reserveOf THEN null`() = runTest {
        // Arrange
        coEvery { walletManagersFacade.getOrCreateWalletManager(USER_WALLET_ID, network) } returns null

        // Act
        val actual = provider.reserveOf(USER_WALLET_ID, network)

        // Assert
        assertThat(actual).isNull()
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
    }
}