package com.tangem.data.txhistory.dump

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.DumpedNetwork
import com.tangem.domain.txhistory.models.TxHistoryDump
import com.tangem.test.mock.MockAccounts
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultTxHistoryDumpRepositoryTest {

    private val taker: TxHistoryDumpTaker = mockk()
    private val store: TxHistoryDumpStore = mockk()

    private val repository = DefaultTxHistoryDumpRepository(taker = taker, store = store)

    private val userWalletId: UserWalletId = DumpFixtures.userWallet.walletId
    private val accountList: AccountList = MockAccounts.createAccountList(
        activeAccounts = 1,
        userWalletId = userWalletId,
    )
    private val ethereum = DumpFixtures.coin(Blockchain.Ethereum, Network.DerivationPath.Card("m/44'/60'/0'/0/0"))
    private val dump = TxHistoryDump(
        userWalletId = userWalletId,
        createdAtMillis = 1_790_025_057_000L,
        networks = listOf(
            DumpedNetwork(
                network = ethereum.network,
                addresses = listOf(
                    DumpFixtures.dumpedAddress(
                        coin = ethereum,
                        tokens = listOf(
                            DumpFixtures.token(
                                network = ethereum.network,
                                contractAddress = "0xdac17f958d2ee523a2206206994597c13d831ec7",
                                symbol = "USDT",
                                decimals = 6,
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(taker, store)
    }

    @Test
    fun `GIVEN a wallet WHEN takeDump THEN the dump is stored and returned`() = runTest {
        // Arrange
        every { taker.take(accountList) } returns dump
        coEvery { store.store(any(), any()) } just Runs

        // Act
        val actual = repository.takeDump(accountList)

        // Assert
        assertThat(actual).isEqualTo(dump)
        coVerify(exactly = 1) { store.store(userWalletId, dump) }
    }

    @Test
    fun `GIVEN the dump fails WHEN takeDump THEN the failure is thrown and the stored dump stays`() = runTest {
        // Arrange
        val failure = IllegalStateException("no accounts")
        every { taker.take(accountList) } throws failure

        // Act
        val actual = runCatching { repository.takeDump(accountList) }

        // Assert
        assertThat(actual.exceptionOrNull()).isSameInstanceAs(failure)
        coVerify(exactly = 0) { store.store(any(), any()) }
    }

    @Test
    fun `GIVEN a stored dump WHEN getDump THEN it is returned`() = runTest {
        // Arrange
        coEvery { store.get(userWalletId) } returns dump

        // Act
        val actual = repository.getDump(userWalletId)

        // Assert
        assertThat(actual).isEqualTo(dump)
    }

    @Test
    fun `GIVEN nothing stored WHEN getDump THEN null`() = runTest {
        // Arrange
        coEvery { store.get(userWalletId) } returns null

        // Act
        val actual = repository.getDump(userWalletId)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN a stored dump WHEN clearDump THEN it is removed`() = runTest {
        // Arrange
        coEvery { store.remove(userWalletId) } just Runs

        // Act
        repository.clearDump(userWalletId)

        // Assert
        coVerify(exactly = 1) { store.remove(userWalletId) }
    }
}