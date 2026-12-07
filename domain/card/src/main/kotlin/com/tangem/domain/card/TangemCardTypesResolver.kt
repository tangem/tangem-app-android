package com.tangem.domain.card

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.Token
import com.tangem.common.card.EllipticCurve
import com.tangem.common.card.FirmwareVersion
import com.tangem.common.card.WalletData
import com.tangem.domain.card.common.extensions.isStart2Coin
import com.tangem.domain.card.common.extensions.isTestCard
import com.tangem.domain.card.common.extensions.isWallet2
import com.tangem.domain.card.common.getTwinCardIdForUser
import com.tangem.domain.demo.models.DemoConfig
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ProductType
import com.tangem.operations.attestation.Attestation

@Suppress("TooManyFunctions")
internal class TangemCardTypesResolver(
    private val card: CardDTO,
    private val productType: ProductType,
    private val walletData: WalletData?,
) : CardTypesResolver {

    override fun isTangemNote(): Boolean {
        val isNote = productType == ProductType.Note
        /**
         * @workaround
         * There were produced 20k Note demo cards that should work like multiwallet (except Onboarding)
         * for that reasons we've just added some specific checks for their BatchId
         */
        val isNotDemoNoteAsMulti = !DemoConfig.isDemoNoteAsMultiwallet(card.cardId)
        return isNote && isNotDemoNoteAsMulti
    }

    override fun isTangemWallet(): Boolean {
        return card.settings.isBackupAllowed && card.settings.isHDWalletAllowed &&
            card.firmwareVersion >= FirmwareVersion.MultiWalletAvailable
    }

    override fun isShibaWallet(): Boolean {
        return card.firmwareVersion.compareTo(FirmwareVersion.KeysImportAvailable) == 0
    }

    override fun isWhiteWallet(): Boolean {
        return walletData == null && card.firmwareVersion <= FirmwareVersion.HDWalletAvailable
    }

    override fun isWallet2(): Boolean = card.isWallet2

    override fun isRing(): Boolean {
        return productType == ProductType.Ring
    }

    override fun isTangemTwins(): Boolean = productType == ProductType.Twins

    override fun isStart2Coin(): Boolean = card.isStart2Coin

    override fun isDevKit(): Boolean = card.batchId == DEV_KIT_CARD_BATCH_ID

    override fun isSingleWallet(): Boolean = !isMultiwalletAllowed() && !isSingleWalletWithToken()

    override fun isSingleWalletWithToken(): Boolean = walletData?.token != null && !isMultiwalletAllowed()

    override fun isSingleCurrency(): Boolean = isSingleWallet() || isSingleWalletWithToken()

    override fun isMultiwalletAllowed(): Boolean {
        return !isTangemTwins() &&
            !card.isStart2Coin &&
            !isTangemNote() &&
            (multiWalletAvailable() || card.wallets.firstOrNull()?.curve == EllipticCurve.Secp256k1)
    }

    private fun multiWalletAvailable() = card.firmwareVersion >= FirmwareVersion.MultiWalletAvailable

    override fun getBlockchain(): Blockchain {
        return when (productType) {
            ProductType.Start2Coin -> if (card.isTestCard) Blockchain.BitcoinTestnet else Blockchain.Bitcoin
            else -> {
                val blockchainName: String = walletData?.blockchain
                    ?: if (productType == ProductType.Note) {
                        return card.getTangemNoteBlockchain() ?: Blockchain.Unknown
                    } else {
                        return Blockchain.Unknown
                    }
                Blockchain.fromBlockchainName(blockchainName)
            }
        }
    }

    override fun getPrimaryToken(): Token? {
        val cardToken = walletData?.token ?: return null

        return with(cardToken) {
            Token(
                name = name,
                symbol = symbol,
                contractAddress = contractAddress,
                decimals = decimals,
            )
        }
    }

    override fun isReleaseFirmwareType(): Boolean = card.firmwareVersion.type == FirmwareVersion.FirmwareType.Release

    override fun getRemainingSignatures(): Int? = card.wallets.firstOrNull()?.remainingSignatures

    override fun getCardId(): String {
        return if (isTangemTwins()) {
            card.getTwinCardIdForUser()
        } else {
            card.cardId
        }
    }

    override fun isTestCard(): Boolean = card.isTestCard

    override fun isAttestationFailed(): Boolean = card.attestation.status == Attestation.Status.Failed

    override fun hasWalletSignedHashes(): Boolean {
        return card.wallets.any { wallet ->
            val totalSignedHashes = wallet.totalSignedHashes ?: 0
            totalSignedHashes > 0
        }
    }

    // Note cards carry their blockchain in wallet data now; previously saved Note wallets without it rely on the batch
    private fun CardDTO.getTangemNoteBlockchain(): Blockchain? = tangemNoteBatches[batchId]

    private fun Blockchain.Companion.fromBlockchainName(blockchainName: String): Blockchain {
        // workaround for BSC (BNB) notes cards
        return when (blockchainName) {
            "BINANCE" -> {
                Blockchain.BSC
            }
            "BINANCE/test" -> {
                Blockchain.BSCTestnet
            }
            "CARDANO" -> {
                Blockchain.Cardano
            }
            else -> {
                fromId(blockchainName)
            }
        }
    }

    private companion object {

        const val DEV_KIT_CARD_BATCH_ID = "CB83"

        val tangemNoteBatches = mapOf(
            "AB01" to Blockchain.Bitcoin,
            "AB02" to Blockchain.Ethereum,
            "AB03" to Blockchain.Cardano,
            "AB04" to Blockchain.Dogecoin,
            "AB05" to Blockchain.BSC,
            "AB06" to Blockchain.XRP,
            "AB07" to Blockchain.Bitcoin,
            "AB08" to Blockchain.Ethereum,
            "AB09" to Blockchain.Bitcoin,
            "AB10" to Blockchain.Ethereum,
            "AB11" to Blockchain.Bitcoin,
            "AB12" to Blockchain.Ethereum,
        )
    }
}