package com.tangem.lib.crypto

import com.tangem.blockchain.blockchains.xrp.XrpAddressService
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.compatibility.l2BlockchainsList
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.lib.crypto.converter.XrpTaggedAddressConverter
import com.tangem.lib.crypto.models.XrpTaggedAddress
import java.math.BigDecimal

/**
 * !!!IMPORTANT!!!
 * Methods for working with different blockchains
 * All methods are depend on specific blockchain or check for specific blockchain
 *
 * Temporary solution for domain specific logic for Blockchain.
 * Instead of creating repositories and unnecessary and overkill use cases
 */
@Suppress("TooManyFunctions")
object BlockchainUtils {

    private const val XRP_X_ADDRESS = 'X'
    private const val TERRA_CLASSIC_USD_COIN_ID = "terrausd"
    private const val TERRA_LUNA_CLASSIC_COIN_ID = "terra-luna"
    private const val TETHER_CONTRACT_ADDRESS = "0xdAC17F958D2ee523a2206206994597C13D831ec7"
    const val SOLANA_TRANSACTION_SIZE_THRESHOLD_BYTES = 930

    /** Decodes XRP Blockchain address */
    fun decodeRippleXAddress(xAddress: String, blockchainId: String): XrpTaggedAddress? {
        return if (blockchainId.toBlockchain() == Blockchain.XRP && xAddress.firstOrNull() == XRP_X_ADDRESS) {
            val decodedAddress = XrpAddressService.decodeXAddress(xAddress)
            decodedAddress?.let(XrpTaggedAddressConverter()::convert)
        } else {
            null
        }
    }

    /** If current [networkId] is Bitcoin */
    fun isBitcoin(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Bitcoin || blockchain == Blockchain.BitcoinTestnet
    }

    /**
     * If current [networkId] is a UTXO chain whose DEX swaps are executed via a provider-supplied PSBT
     * (signed and broadcast by the SDK's `PsbtProvider`): Bitcoin, Litecoin, Dogecoin, Dash, Bitcoin Cash.
     *
     * This is an explicit allowlist, not a "Bitcoin-based" category: other UTXO chains such as Ravencoin
     * are excluded because `PsbtProviderFactory` resolves them to a no-op provider.
     */
    fun isPsbtSwapSupported(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Bitcoin ||
            blockchain == Blockchain.BitcoinTestnet ||
            blockchain == Blockchain.Litecoin ||
            blockchain == Blockchain.Dogecoin ||
            blockchain == Blockchain.Dash ||
            blockchain == Blockchain.BitcoinCash ||
            blockchain == Blockchain.BitcoinCashTestnet
    }

    /** Checks if the current [networkId] uses a custom fee converter */
    fun isUseBitcoinFeeConverter(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return isBitcoin(networkId) || blockchain == Blockchain.Fact0rn
    }

    /** If current [networkId] is Tezos */
    fun isTezos(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Tezos
    }

    fun isCardano(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Cardano
    }

    /** If current [networkId] is BeaconChain */
    fun isBeaconChain(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Binance || blockchain == Blockchain.BinanceTestnet
    }

    /** If current [networkId] is Polygon */
    fun isPolygonChain(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Polygon || blockchain == Blockchain.PolygonTestnet
    }

    fun isTron(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Tron || blockchain == Blockchain.TronTestnet
    }

    fun isTon(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.TON || blockchain == Blockchain.TONTestnet
    }

    fun isSupportedNetworkId(
        networkId: String,
        excludedBlockchains: ExcludedBlockchains,
        hotExcludedBlockchains: Set<Blockchain>,
        hasOnlyHotWallets: Boolean = false,
        coinId: String? = null,
        contractAddress: String? = null,
    ): Boolean {
        val blockchain = networkId.toBlockchain() ?: return false

        if (blockchain in excludedBlockchains) return false
        if (hasOnlyHotWallets && blockchain in hotExcludedBlockchains) return false

        if (!contractAddress.isNullOrEmpty()) {
            if (!blockchain.canHandleTokens()) return false
            if (coinId != null && !isNotBlockedByTerraV1Filter(networkId, coinId)) return false
        }

        return true
    }

    fun isArbitrum(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Arbitrum
    }

    fun isAvalanche(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Avalanche || blockchain == Blockchain.AvalancheTestnet
    }

    fun isSolana(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Solana
    }

    fun isPolkadot(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Polkadot || blockchain == Blockchain.PolkadotTestnet
    }

    fun isCosmos(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Cosmos || blockchain == Blockchain.CosmosTestnet
    }

    fun isBSC(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.BSC || blockchain == Blockchain.BSCTestnet
    }

    fun isEthereum(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return blockchain == Blockchain.Ethereum || blockchain == Blockchain.EthereumTestnet
    }

    fun isClore(networkId: String): Boolean {
        return networkId.toBlockchain() == Blockchain.Clore
    }

    data class BlockchainInfo(
        val blockchainId: String,
        val name: String,
        val protocolName: String,
    )

    fun getNetworkInfo(networkId: String): BlockchainInfo? {
        val blockchain = Blockchain.fromNetworkId(networkId) ?: return null

        return BlockchainInfo(
            blockchainId = blockchain.id,
            name = getNetworkNameWithoutTestnet(blockchain),
            protocolName = getTokenStandardName(blockchain).orEmpty(),
        )
    }

    fun isL2Network(networkId: String): Boolean {
        val blockchain = Blockchain.fromNetworkId(networkId) ?: return false
        return l2BlockchainsList.contains(blockchain)
    }

    fun getTezosThreshold(): BigDecimal = BigDecimal.ONE.movePointLeft(Blockchain.Tezos.decimals())

    /**
     * Blockchains not affecting total balance counting on errors
     */
    fun isIncludeToBalanceOnError(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return when (blockchain) {
            Blockchain.Binance, Blockchain.BinanceTestnet -> true
            else -> false
        }
    }

    fun isIncludeStakingTotalBalance(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()

        return blockchain != Blockchain.Cardano
    }

    fun isStakingRewardUnavailable(networkId: String, isCoin: Boolean): Boolean {
        val isP2PEthPool = isEthereum(networkId) && isCoin

        return isSolana(networkId) || isBSC(networkId) || isTon(networkId) || isP2PEthPool
    }

    /** Checks if the blockchain uses case-insensitive contract addresses */
    fun isCaseInsensitiveContractAddress(networkId: String): Boolean {
        val blockchain = networkId.toBlockchain()

        return blockchain?.isEvm() == true
    }

    /**
     * The one blockchain → token standard mapping (ERC20, BEP20, …): network labels and the domain
     * `Network.StandardType` both derive from it. `null` when the chain's tokens have no named standard.
     */
    fun getTokenStandardName(blockchain: Blockchain): String? {
        return when (blockchain) {
            Blockchain.Ethereum, Blockchain.EthereumTestnet -> "ERC20"
            Blockchain.BSC, Blockchain.BSCTestnet -> "BEP20"
            Blockchain.Binance, Blockchain.BinanceTestnet -> "BEP2"
            Blockchain.Tron, Blockchain.TronTestnet -> "TRC20"
            Blockchain.Chiliz, Blockchain.ChilizTestnet -> "CAP20"
            Blockchain.TON -> "TON"
            else -> null
        }
    }

    fun getTokenStandardName(networkId: String): String? {
        return Blockchain.fromNetworkId(networkId)?.let(::getTokenStandardName)
    }

    private fun getNetworkNameWithoutTestnet(blockchain: Blockchain): String {
        return blockchain.fullName.replace(oldValue = " Testnet", newValue = "")
    }

    /**
     * Checks if token is not blocked by TerraV1 (Terra Classic) filter.
     * For non-TerraV1 networks, tokens are never blocked.
     * For TerraV1 network, all tokens are blocked except native coin (LUNC) and TerraClassicUSD (USTC).
     *
     * @param networkId network ID (e.g. "terra")
     * @param coinId token/coin ID (e.g. "terrausd")
     * @return true if token is not blocked, false otherwise
     */
    fun isNotBlockedByTerraV1Filter(networkId: String, coinId: String): Boolean {
        return Blockchain.fromNetworkId(networkId) != Blockchain.TerraV1 ||
            coinId == TERRA_CLASSIC_USD_COIN_ID ||
            coinId == TERRA_LUNA_CLASSIC_COIN_ID
    }

    /**
     * Checks if the given coin is Tether on Ethereum network, which may require special handling in some cases.
     */
    fun isTetherInEthereum(networkId: String, contractAddress: String): Boolean {
        val blockchain = networkId.toBlockchain()
        return (blockchain == Blockchain.Ethereum || blockchain == Blockchain.EthereumTestnet) &&
            contractAddress.equals(TETHER_CONTRACT_ADDRESS, ignoreCase = true)
    }

    private fun String.toBlockchain(): Blockchain? = Blockchain.fromNetworkId(this)
}