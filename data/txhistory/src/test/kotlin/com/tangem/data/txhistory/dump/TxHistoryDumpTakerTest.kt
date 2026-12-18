package com.tangem.data.txhistory.dump

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.DumpedNetwork
import com.tangem.domain.txhistory.models.TxHistoryDump
import com.tangem.test.mock.MockAccounts
import org.junit.jupiter.api.Test

internal class TxHistoryDumpTakerTest {

    private val taker = TxHistoryDumpTaker(
        currentTimeProvider = { NOW },
        excludedBlockchains = ExcludedBlockchains(),
    )

    private val userWalletId = DumpFixtures.userWallet.walletId
    private val ethereum = DumpFixtures.coin(Blockchain.Ethereum)
    private val polygon = DumpFixtures.coin(Blockchain.Polygon)
    private val usdt = DumpFixtures.token(ethereum.network, contractAddress = USDT, symbol = "USDT", decimals = 6)
    private val usdc = DumpFixtures.token(ethereum.network, contractAddress = USDC, symbol = "USDC", decimals = 6)

    @Test
    fun `GIVEN accounts of two networks WHEN take THEN each network holds its coin and tokens`() {
        // Arrange
        val accountList = accountList(personal(index = 0, ethereum, usdt), personal(index = 1, polygon))

        // Act
        val actual = taker.take(accountList)

        // Assert
        assertThat(actual).isEqualTo(
            TxHistoryDump(
                userWalletId = userWalletId,
                createdAtMillis = NOW,
                networks = listOf(
                    DumpedNetwork(ethereum.network, listOf(dumped(0, ethereum, usdt))),
                    DumpedNetwork(polygon.network, listOf(dumped(1, polygon))),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN two accounts with the same network WHEN take THEN each keeps only the tokens of its own account`() {
        // Arrange
        val accountList = accountList(personal(index = 0, ethereum, usdt), personal(index = 1, ethereum, usdc))

        // Act
        val actual = taker.take(accountList)

        // Assert
        assertThat(actual.networks).containsExactly(
            DumpedNetwork(
                network = ethereum.network,
                addresses = listOf(dumped(0, ethereum, usdt), dumped(1, ethereum, usdc)),
            ),
        )
    }

    @Test
    fun `GIVEN accounts on different derivation paths WHEN take THEN each network keeps the coin of its account`() {
        // Arrange
        val mainEthereum = DumpFixtures.coin(Blockchain.Ethereum, Network.DerivationPath.Card(MAIN_PATH))
        val mainUsdt = DumpFixtures.token(mainEthereum.network, USDT, symbol = "USDT", decimals = 6)
        val secondEthereum = DumpFixtures.coin(Blockchain.Ethereum, Network.DerivationPath.Custom(SECOND_PATH))
        val secondUsdc = DumpFixtures.token(secondEthereum.network, USDC, symbol = "USDC", decimals = 6)
        val accountList = accountList(
            personal(index = 0, mainEthereum, mainUsdt),
            personal(index = 1, secondEthereum, secondUsdc),
        )

        // Act
        val actual = taker.take(accountList)

        // Assert
        assertThat(actual.networks).containsExactly(
            DumpedNetwork(mainEthereum.network, listOf(dumped(0, mainEthereum, mainUsdt))),
            DumpedNetwork(secondEthereum.network, listOf(dumped(1, secondEthereum, secondUsdc))),
        )
    }

    @Test
    fun `GIVEN a token without the coin of its network WHEN take THEN the coin is made from the network`() {
        // Arrange
        val accountList = accountList(personal(index = 0, usdt))

        // Act
        val actual = taker.take(accountList)

        // Assert
        assertThat(actual.networks).containsExactly(
            DumpedNetwork(ethereum.network, listOf(dumped(0, ethereum, usdt))),
        )
    }

    @Test
    fun `GIVEN the one account of a single-currency wallet WHEN take THEN its coin is dumped`() {
        // Arrange
        val bitcoin = DumpFixtures.coin(Blockchain.Bitcoin)
        val accountList = AccountList.empty(userWalletId = userWalletId, cryptoCurrencies = listOf(bitcoin))

        // Act
        val actual = taker.take(accountList)

        // Assert
        assertThat(actual.networks).containsExactly(
            DumpedNetwork(bitcoin.network, listOf(DumpFixtures.dumpedAddress(bitcoin))),
        )
    }

    @Test
    fun `GIVEN a joint account WHEN take THEN its networks are left out`() {
        // Arrange
        val joint = MockAccounts.createJointAccount(userWalletId = userWalletId, cryptoCurrencies = listOf(polygon))
        val accountList = accountList(personal(index = 0, ethereum), joint)

        // Act
        val actual = taker.take(accountList)

        // Assert
        assertThat(actual.networks.map { it.network }).containsExactly(ethereum.network)
    }

    /** What the taker writes for the account [personal] makes of the same arguments */
    private fun dumped(index: Int, coin: CryptoCurrency.Coin, vararg tokens: CryptoCurrency.Token) = DumpFixtures
        .dumpedAddress(
            coin = coin,
            tokens = tokens.toList(),
            accountName = MockAccounts.createAccount(derivationIndex = index).accountName,
        )

    private fun personal(index: Int, vararg currencies: CryptoCurrency): Account.Personal {
        return MockAccounts.createAccount(
            derivationIndex = index,
            cryptoCurrencies = currencies.toList(),
            userWalletId = userWalletId,
        )
    }

    private fun accountList(vararg accounts: Account): AccountList {
        return AccountList(
            userWalletId = userWalletId,
            accounts = accounts.toList(),
            totalAccounts = accounts.count { it is Account.Personal },
            totalArchivedAccounts = 0,
            totalJointAccounts = accounts.count { it is Account.Joint },
        ).getOrNull()!!
    }

    private companion object {
        const val NOW = 1_790_025_057_000L
        const val USDT = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        const val USDC = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val MAIN_PATH = "m/44'/60'/0'/0/0"
        const val SECOND_PATH = "m/44'/60'/1'/0/0"
    }
}