package com.tangem.data.txhistory.csv.blockpit

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.common.test.domain.card.MockScanResponseFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.domain.card.configs.GenericCardConfig
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet

internal object BlockpitFixtures {

    private val userWallet: UserWallet.Cold = MockUserWalletFactory.create(
        scanResponse = MockScanResponseFactory.create(
            cardConfig = GenericCardConfig(maxWalletCount = 2),
            derivedKeys = emptyMap(),
        ),
    )

    private val factory = CryptoCurrencyFactory(excludedBlockchains = ExcludedBlockchains())

    fun coin(blockchain: Blockchain): CryptoCurrency.Coin {
        val derivationPath = Network.DerivationPath.None
        val network = factory.networkFactory.create(
            networkId = Network.ID(value = blockchain.toNetworkId(), derivationPath = derivationPath),
            derivationPath = derivationPath,
            userWallet = userWallet,
        )!!

        return factory.createCoin(network)
    }
}