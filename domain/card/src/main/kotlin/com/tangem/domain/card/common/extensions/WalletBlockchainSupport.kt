package com.tangem.domain.card.common.extensions

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.card.EllipticCurve
import com.tangem.common.card.FirmwareVersion
import com.tangem.domain.card.CardTypesResolver
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.card.configs.CardConfig
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.wallet.UserWallet

val hotWalletExcludedBlockchains = setOf(
    Blockchain.Hedera,
    Blockchain.HederaTestnet,
)

private val FirmwareVersion.Companion.SolanaTokensAvailable
    get() = FirmwareVersion(4, 52)

/**
 * Which blockchains and tokens a [UserWallet] can work with.
 *
 * Supported lists are computed once per instance, so create one per check or per loop and don't keep it: the card's

 */
interface WalletBlockchainSupport {

    /** Blockchains the wallet supports, without checking that the card has a wallet for their curve */
    val supportedBlockchains: List<Blockchain>

    fun canHandleBlockchain(blockchain: Blockchain): Boolean

    fun canHandleToken(blockchain: Blockchain): Boolean

    fun getTokenUnsupportedReason(blockchain: Blockchain): TokenUnsupportedReason?
}

enum class TokenUnsupportedReason {
    NetworkTokensUnsupported,
    UnsupportedCurve,
}

fun UserWallet.blockchainSupport(excludedBlockchains: ExcludedBlockchains): WalletBlockchainSupport {
    return when (this) {
        is UserWallet.Cold -> ColdWalletBlockchainSupport(
            card = scanResponse.card,
            cardTypesResolver = cardTypesResolver,
            excludedBlockchains = excludedBlockchains,
        )
        is UserWallet.Hot -> HotWalletBlockchainSupport(excludedBlockchains)
    }
}

private class HotWalletBlockchainSupport(
    private val excludedBlockchains: ExcludedBlockchains,
) : WalletBlockchainSupport {

    override val supportedBlockchains: List<Blockchain> by lazy {
        Blockchain.entries.filter(::canHandleBlockchain)
    }

    override fun canHandleBlockchain(blockchain: Blockchain): Boolean {
        return !blockchain.isTestnet() &&
            blockchain !in excludedBlockchains &&
            blockchain !in hotWalletExcludedBlockchains
    }

    override fun canHandleToken(blockchain: Blockchain): Boolean {
        return canHandleBlockchain(blockchain) && blockchain.canHandleTokens()
    }

    override fun getTokenUnsupportedReason(blockchain: Blockchain): TokenUnsupportedReason? {
        return if (blockchain in hotWalletExcludedBlockchains) {
            TokenUnsupportedReason.NetworkTokensUnsupported
        } else {
            null
        }
    }
}

private class ColdWalletBlockchainSupport(
    private val card: CardDTO,
    private val cardTypesResolver: CardTypesResolver,
    private val excludedBlockchains: ExcludedBlockchains,
) : WalletBlockchainSupport {

    private val cardConfig: CardConfig by lazy { CardConfig.createConfig(card) }

    override val supportedBlockchains: List<Blockchain> by lazy { getProductBlockchains() }

    private val supportedBlockchainsSet: Set<Blockchain> by lazy { supportedBlockchains.toSet() }

    private val supportedTokens: Set<Blockchain> by lazy { getTokenBlockchains() }

    override fun canHandleBlockchain(blockchain: Blockchain): Boolean {
        return canHandle(blockchain = blockchain, isSupported = blockchain in supportedBlockchainsSet)
    }

    override fun canHandleToken(blockchain: Blockchain): Boolean {
        return canHandle(blockchain = blockchain, isSupported = blockchain in supportedTokens)
    }

    override fun getTokenUnsupportedReason(blockchain: Blockchain): TokenUnsupportedReason? {
        return when {
            blockchain == Blockchain.Solana && blockchain !in supportedTokens -> {
                TokenUnsupportedReason.NetworkTokensUnsupported
            }
            !canHandleToken(blockchain) -> TokenUnsupportedReason.UnsupportedCurve
            else -> null
        }
    }

    private fun canHandle(blockchain: Blockchain, isSupported: Boolean): Boolean {
        val primaryCurve = cardConfig.primaryCurve(blockchain)
        val isWalletForCurveExists = card.wallets.any { it.curve == primaryCurve }

        // fixme: check for first wallets with 1 curve and remove condition
        return if (cardTypesResolver.isTangemWallet() || cardTypesResolver.isWallet2()) {
            isSupported && isWalletForCurveExists
        } else {
            isSupported
        }
    }

    private fun getProductBlockchains(): List<Blockchain> {
        val blockchains = when {
            card.firmwareVersion < FirmwareVersion.MultiWalletAvailable -> {
                Blockchain.fromCurve(EllipticCurve.Secp256k1)
            }
            // old multi-wallet cards support only the curves of their wallets
            !cardTypesResolver.isWallet2() && !cardTypesResolver.isTangemWallet() -> {
                card.wallets.flatMap { Blockchain.fromCurve(it.curve) }.distinct()
            }
            else -> Blockchain.entries
        }

        return blockchains
            .filter { cardTypesResolver.isTestCard() == it.isTestnet() }
            .filterNot(::isUnsupportedByFirmware)
            .filter { it !in excludedBlockchains }
    }

    private fun isUnsupportedByFirmware(blockchain: Blockchain): Boolean {
        return when (blockchain) {
            Blockchain.Quai, Blockchain.QuaiTestnet,
            Blockchain.Adi, Blockchain.AdiTestnet,
            Blockchain.SeiEvm, Blockchain.SeiEvmTestnet,
            -> card.firmwareVersion <= FirmwareVersion.HDWalletAvailable
            else -> false
        }
    }

    private fun getTokenBlockchains(): Set<Blockchain> {
        val tokenBlockchains = supportedBlockchains.filterTo(mutableSetOf(), Blockchain::canHandleTokens)

        if (card.firmwareVersion < FirmwareVersion.SolanaTokensAvailable) {
            tokenBlockchains -= setOf(Blockchain.Solana, Blockchain.SolanaTestnet)
        }

        return tokenBlockchains
    }
}