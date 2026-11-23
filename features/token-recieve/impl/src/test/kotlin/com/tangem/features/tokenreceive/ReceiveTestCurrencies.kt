package com.tangem.features.tokenreceive

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network

internal fun createCoin(
    blockchain: Blockchain,
    extrasType: Network.TransactionExtrasType = Network.TransactionExtrasType.NONE,
    name: String = blockchain.fullName,
): CryptoCurrency.Coin = CryptoCurrency.Coin(
    id = createId(blockchain, CryptoCurrency.ID.Prefix.COIN_PREFIX),
    network = createNetwork(blockchain, Network.StandardType.Unspecified(blockchain.name), extrasType),
    name = name,
    symbol = blockchain.currency,
    decimals = 8,
    iconUrl = null,
    isCustom = false,
)

internal fun createToken(
    blockchain: Blockchain,
    standardType: Network.StandardType,
    name: String = "Tether",
    symbol: String = "USDT",
    extrasType: Network.TransactionExtrasType = Network.TransactionExtrasType.NONE,
): CryptoCurrency.Token = CryptoCurrency.Token(
    id = createId(blockchain, CryptoCurrency.ID.Prefix.TOKEN_PREFIX),
    network = createNetwork(blockchain, standardType, extrasType),
    name = name,
    symbol = symbol,
    decimals = 6,
    iconUrl = null,
    isCustom = false,
    contractAddress = "0xdac17f958d2ee523a2206206994597c13d831ec7",
)

private fun createId(blockchain: Blockchain, prefix: CryptoCurrency.ID.Prefix) = CryptoCurrency.ID(
    prefix = prefix,
    body = CryptoCurrency.ID.Body.NetworkId(blockchain.toNetworkId()),
    suffix = CryptoCurrency.ID.Suffix.RawID(blockchain.id),
)

private fun createNetwork(
    blockchain: Blockchain,
    standardType: Network.StandardType,
    extrasType: Network.TransactionExtrasType,
) = Network(
    id = Network.ID(value = blockchain.toNetworkId(), derivationPath = Network.DerivationPath.None),
    name = blockchain.fullName,
    currencySymbol = blockchain.currency,
    derivationPath = Network.DerivationPath.None,
    isTestnet = false,
    standardType = standardType,
    hasFiatFeeRate = true,
    canHandleTokens = true,
    transactionExtrasType = extrasType,
    nameResolvingType = Network.NameResolvingType.NONE,
)