package com.tangem.data.managetokens.utils

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.compatibility.applyL2Compatibility
import com.tangem.blockchainsdk.compatibility.getL2CompatibilityTokenComparison
import com.tangem.blockchainsdk.compatibility.l2BlockchainsList
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.blockchainsdk.utils.toCoinId
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.data.common.currency.getCoinId
import com.tangem.data.common.currency.getTokenId
import com.tangem.data.common.currency.isCustomIn
import com.tangem.data.common.network.NetworkFactory
import com.tangem.datasource.api.tangemTech.models.CoinsResponse
import com.tangem.datasource.api.tangemTech.models.UserTokensResponse
import com.tangem.data.managetokens.testnet.models.TestnetTokensConfig
import com.tangem.domain.card.common.extensions.blockchainSupport
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency.SourceNetwork
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.derivations.derivationStyleProvider
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.logging.TangemLogger

@Suppress("LargeClass")
internal class ManagedCryptoCurrencyFactory(
    private val networkFactory: NetworkFactory,
    private val excludedBlockchains: ExcludedBlockchains,
) {

    fun create(
        coinsResponse: CoinsResponse,
        tokensResponse: UserTokensResponse?,
        userWallet: UserWallet?,
        accountDerivation: AccountDerivation,
        allowedNetworkIds: Set<Network.RawID>? = null,
    ): List<ManagedCryptoCurrency> {
        return coinsResponse.coins.mapNotNull { coin ->
            createToken(
                coinResponse = coin,
                tokensResponse = tokensResponse,
                imageHost = coinsResponse.imageHost,
                userWallet = userWallet,
                accountDerivation = accountDerivation,
                allowedNetworkIds = allowedNetworkIds,
            )
        }
    }

    fun createWithCustomTokens(
        coinsResponse: CoinsResponse,
        tokensResponse: UserTokensResponse,
        userWallet: UserWallet,
        accountDerivation: AccountDerivation,
        allowedNetworkIds: Set<Network.RawID>? = null,
    ): List<ManagedCryptoCurrency> {
        val customTokens = createCustomTokens(
            tokensResponse = tokensResponse,
            userWallet = userWallet,
            accountDerivation = accountDerivation,
        )
        val tokens = create(
            coinsResponse = coinsResponse,
            tokensResponse = tokensResponse,
            userWallet = userWallet,
            accountDerivation = accountDerivation,
            allowedNetworkIds = allowedNetworkIds,
        )

        return customTokens + tokens
    }

    fun createTestnetWithCustomTokens(
        testnetTokensConfig: TestnetTokensConfig,
        tokensResponse: UserTokensResponse?,
        userWallet: UserWallet,
        accountDerivation: AccountDerivation,
        allowedNetworkIds: Set<Network.RawID>? = null,
    ): List<ManagedCryptoCurrency> {
        val customTokens = tokensResponse
            ?.let { userTokensResponse ->
                createCustomTokens(
                    tokensResponse = userTokensResponse,
                    userWallet = userWallet,
                    accountDerivation = accountDerivation,
                )
            }
            .orEmpty()
        val testnetTokens = testnetTokensConfig.tokens.map { testnetToken ->
            val addedInNetworks = findAddedInNetworks(
                currencyId = testnetToken.id,
                tokensResponse = tokensResponse,
                userWallet = userWallet,
                accountDerivation = accountDerivation,
            )
            val addedNetworkIds = addedInNetworks.mapTo(hashSetOf()) { it.id.rawId }

            ManagedCryptoCurrency.Token(
                id = ManagedCryptoCurrency.ID(testnetToken.id),
                name = testnetToken.name,
                symbol = testnetToken.symbol,
                iconUrl = getIconUrl(testnetToken.id),
                availableNetworks = testnetToken.networks?.mapNotNull { network ->
                    createSource(
                        networkId = network.id,
                        contractAddress = network.address,
                        decimals = network.decimalCount,
                        userWallet = userWallet,
                        accountDerivation = accountDerivation,
                        allowedNetworkIds = allowedNetworkIds,
                        addedNetworkIds = addedNetworkIds,
                    )
                }.orEmpty(),
                addedIn = addedInNetworks,
            )
        }

        return customTokens + testnetTokens
    }

    /** [tokensResponse] already reflects the user's added tokens, so it is never filtered by [allowedNetworkIds]. */
    private fun createCustomTokens(
        tokensResponse: UserTokensResponse,
        userWallet: UserWallet,
        accountDerivation: AccountDerivation,
    ): List<ManagedCryptoCurrency> = tokensResponse.tokensOf(accountDerivation)
        .mapNotNull { token ->
            maybeCreateCustomToken(
                token = token,
                userWallet = userWallet,
                accountDerivation = accountDerivation,
            )
        }

    private fun maybeCreateCustomToken(
        token: UserTokensResponse.Token,
        userWallet: UserWallet,
        accountDerivation: AccountDerivation,
    ): ManagedCryptoCurrency? {
        val blockchain = Blockchain.fromNetworkId(token.networkId)
            ?.takeUnless { it in excludedBlockchains }
            ?: return null

        val network = createNetwork(
            blockchain = blockchain,
            extraDerivationPath = token.derivationPath,
            userWallet = userWallet,
            canHandleTokens = userWallet.blockchainSupport(excludedBlockchains).canHandleToken(blockchain),
            accountDerivation = accountDerivation,
        ) ?: return null

        if (!checkIsCustomToken(token, network.derivationPath)) {
            return null
        }

        val contractAddress = token.contractAddress

        return if (contractAddress.isNullOrBlank()) {
            ManagedCryptoCurrency.Custom.Coin(
                currencyId = getCoinId(network, blockchain.toCoinId()),
                name = token.name,
                symbol = token.symbol,
                iconUrl = getIconUrl(blockchain.id),
                network = network,
            )
        } else {
            ManagedCryptoCurrency.Custom.Token(
                currencyId = getTokenId(
                    network = network,
                    rawTokenId = token.id?.let { CryptoCurrency.RawID(it) },
                    contractAddress = contractAddress,
                ),
                name = token.name,
                symbol = token.symbol,
                iconUrl = token.id?.let { getIconUrl(it) },
                contractAddress = contractAddress,
                network = network,
                decimals = token.decimals,
            )
        }
    }

    @Suppress("LongParameterList")
    private fun createToken(
        coinResponse: CoinsResponse.Coin,
        tokensResponse: UserTokensResponse?,
        imageHost: String?,
        userWallet: UserWallet?,
        accountDerivation: AccountDerivation,
        allowedNetworkIds: Set<Network.RawID>?,
    ): ManagedCryptoCurrency? {
        if (coinResponse.networks.isEmpty() || !coinResponse.active) return null

        val addedInNetworks = findAddedInNetworks(
            currencyId = coinResponse.id,
            tokensResponse = tokensResponse,
            userWallet = userWallet,
            accountDerivation = accountDerivation,
        )
        val addedNetworkIds = addedInNetworks.mapTo(hashSetOf()) { it.id.rawId }

        val availableNetworks = coinResponse.networks
            .applyL2Compatibility(coinResponse.id)
            .filterTerraTokens(coinResponse.id)
            .mapNotNull { network ->
                createSource(
                    networkId = network.networkId,
                    contractAddress = network.contractAddress,
                    decimals = network.decimalCount?.toInt(),
                    userWallet = userWallet,
                    accountDerivation = accountDerivation,
                    allowedNetworkIds = allowedNetworkIds,
                    addedNetworkIds = addedNetworkIds,
                    isFeatured = network.featured == true,
                    isPopular = network.popular == true,
                )
            }
            .ifEmpty { return null }

        return ManagedCryptoCurrency.Token(
            id = ManagedCryptoCurrency.ID(coinResponse.id),
            name = coinResponse.name,
            symbol = coinResponse.symbol,
            iconUrl = getIconUrl(coinResponse.id, imageHost),
            availableNetworks = availableNetworks,
            addedIn = addedInNetworks,
        )
    }

    /**
     * [addedNetworkIds] (networks the currency is already added on) bypass [allowedNetworkIds] filtering —
     * otherwise a network dropped from the allowlist would silently disappear from the list with no way
     * to remove it.
     */
    @Suppress("LongParameterList")
    private fun createSource(
        networkId: String,
        contractAddress: String?,
        decimals: Int?,
        userWallet: UserWallet?,
        extraDerivationPath: String? = null,
        accountDerivation: AccountDerivation,
        allowedNetworkIds: Set<Network.RawID>?,
        addedNetworkIds: Set<Network.RawID> = emptySet(),
        isFeatured: Boolean = false,
        isPopular: Boolean = false,
    ): SourceNetwork? {
        val blockchain = Blockchain.fromNetworkId(networkId)
            ?.takeUnless { it in excludedBlockchains }
            ?: return null

        val isAlreadyAdded = Network.RawID(blockchain.toNetworkId()) in addedNetworkIds
        if (!isAlreadyAdded && !blockchain.isAllowedIn(allowedNetworkIds)) {
            return null
        }

        val network = createNetwork(
            blockchain = blockchain,
            extraDerivationPath = extraDerivationPath,
            userWallet = userWallet,
            canHandleTokens = userWallet?.blockchainSupport(excludedBlockchains)?.canHandleToken(blockchain) == true,
            accountDerivation = accountDerivation,
        ) ?: return null

        return when {
            contractAddress.isNullOrBlank() -> SourceNetwork.Main(
                network = network,
                decimals = blockchain.decimals(),
                isL2Network = l2BlockchainsList.contains(blockchain),
                isFeatured = isFeatured,
                isPopular = isPopular,
            )
            // use general check from blockchain, check availability for card in place of use
            blockchain.canHandleTokens() -> {
                val formattedContractAddress = blockchain.reformatContractAddress(contractAddress)
                if (formattedContractAddress == null) {
                    TangemLogger.w("Couldn't reformat $contractAddress")
                    return null
                }
                SourceNetwork.Default(
                    network = network,
                    decimals = decimals ?: return null,
                    contractAddress = formattedContractAddress,
                    isFeatured = isFeatured,
                    isPopular = isPopular,
                )
            }
            else -> null
        }
    }

    private fun findAddedInNetworks(
        currencyId: String,
        tokensResponse: UserTokensResponse?,
        userWallet: UserWallet?,
        accountDerivation: AccountDerivation,
    ): Set<Network> {
        if (tokensResponse == null) return emptySet()

        return tokensResponse.tokensOf(accountDerivation)
            .filter { getL2CompatibilityTokenComparison(it, currencyId) }
            .mapNotNullTo(mutableSetOf()) { token ->
                val blockchain = Blockchain.fromNetworkId(token.networkId)

                if (blockchain != null && blockchain !in excludedBlockchains) {
                    val blockchainSupport = userWallet?.blockchainSupport(excludedBlockchains)

                    createNetwork(
                        blockchain = blockchain,
                        extraDerivationPath = token.derivationPath,
                        userWallet = userWallet,
                        canHandleTokens = blockchainSupport?.canHandleToken(blockchain) != false,
                        accountDerivation = accountDerivation,
                    )
                } else {
                    null
                }
            }
    }

    /**
     * A joint account has one path for every network, so a token's own derivation path does not apply to it; its
     * networks are always built for a known wallet.
     */
    private fun createNetwork(
        blockchain: Blockchain,
        extraDerivationPath: String?,
        userWallet: UserWallet?,
        canHandleTokens: Boolean,
        accountDerivation: AccountDerivation,
    ): Network? {
        return when (accountDerivation) {
            is AccountDerivation.Personal -> networkFactory.create(
                blockchain = blockchain,
                extraDerivationPath = extraDerivationPath,
                derivationStyleProvider = userWallet?.derivationStyleProvider,
                canHandleTokens = canHandleTokens,
                accountIndex = accountDerivation.index,
            )
            is AccountDerivation.Joint -> networkFactory.create(
                blockchain = blockchain,
                derivationPath = accountDerivation.path,
                userWallet = userWallet ?: return null,
            )
        }
    }

    /** A joint account's custom tokens never become its currencies, so they are neither listed nor counted as added */
    private fun UserTokensResponse.tokensOf(accountDerivation: AccountDerivation): List<UserTokensResponse.Token> {
        return when (accountDerivation) {
            is AccountDerivation.Joint -> tokens.filterNot { it.isCustomIn(accountDerivation.path) }
            is AccountDerivation.Personal -> tokens
        }
    }

    private fun getIconUrl(id: String, imageHost: String? = DEFAULT_IMAGE_HOST): String {
        return "${imageHost ?: DEFAULT_IMAGE_HOST}large/$id.png"
    }

    private fun checkIsCustomToken(token: UserTokensResponse.Token, derivationPath: Network.DerivationPath): Boolean {
        return token.id.isNullOrBlank() || derivationPath is Network.DerivationPath.Custom
    }

    /**
     * Filter tokens for TerraV1 (Terra Classic) network.
     * Only native coin (LUNC) and TerraClassicUSD (USTC) are allowed.
     */
    private fun List<CoinsResponse.Coin.Network>.filterTerraTokens(coinId: String): List<CoinsResponse.Coin.Network> {
        return filter { network -> BlockchainUtils.isNotBlockedByTerraV1Filter(network.networkId, coinId) }
    }

    private companion object {
        const val DEFAULT_IMAGE_HOST = "https://s3.eu-central-1.amazonaws.com/tangem.api/coins/"
    }
}