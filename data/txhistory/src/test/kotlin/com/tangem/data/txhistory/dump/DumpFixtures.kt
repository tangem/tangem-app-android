package com.tangem.data.txhistory.dump

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.common.test.domain.card.MockScanResponseFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.domain.card.configs.GenericCardConfig
import com.tangem.domain.models.account.AccountName
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.txhistory.models.DumpedAddress

/**
 * Currencies built with the factories of the app. The token goes by the plain factory call: the one from the SDK token
 * builds an icon with `android.net.Uri`.
 */
internal object DumpFixtures {

    val userWallet: UserWallet.Cold = MockUserWalletFactory.create(
        scanResponse = MockScanResponseFactory.create(
            cardConfig = GenericCardConfig(maxWalletCount = 2),
            derivedKeys = emptyMap(),
        ),
    )

    private val factory = CryptoCurrencyFactory(excludedBlockchains = ExcludedBlockchains())

    fun coin(
        blockchain: Blockchain,
        derivationPath: Network.DerivationPath = Network.DerivationPath.None,
    ): CryptoCurrency.Coin {
        val network = factory.networkFactory.create(
            networkId = Network.ID(value = blockchain.toNetworkId(), derivationPath = derivationPath),
            derivationPath = derivationPath,
            userWallet = userWallet,
        )!!

        return factory.createCoin(network)
    }

    /** What the dump holds for an account: the main one unless another name is given */
    fun dumpedAddress(
        coin: CryptoCurrency.Coin,
        tokens: List<CryptoCurrency.Token> = emptyList(),
        accountName: AccountName = AccountName.DefaultMain,
    ) = DumpedAddress(accountName = accountName, network = coin.network, coin = coin, tokens = tokens)

    fun token(
        network: Network,
        contractAddress: String,
        symbol: String,
        decimals: Int,
        id: String? = null,
    ): CryptoCurrency.Token {
        return factory.createToken(
            network = network,
            rawId = id?.let(CryptoCurrency::RawID),
            name = "$symbol token",
            symbol = symbol,
            decimals = decimals,
            contractAddress = contractAddress,
        )
    }
}