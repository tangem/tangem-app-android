package com.tangem.domain.card.common.extensions

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.card.CardWallet
import com.tangem.common.card.EllipticCurve
import com.tangem.common.card.FirmwareVersion
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ProductType
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.operations.attestation.Attestation
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.util.Date

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WalletBlockchainSupportTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN wallet WHEN checking blockchains and tokens THEN supported ones are returned`(model: SupportModel) {
        // Arrange
        val blockchainSupport = model.wallet.blockchainSupport(model.excludedBlockchains)

        // Act
        val actual = SupportResult(
            supported = blockchainSupport.supportedBlockchains.filter { it in CHECKED }.toSet(),
            blockchains = CHECKED.filter(blockchainSupport::canHandleBlockchain).toSet(),
            tokens = CHECKED.filter(blockchainSupport::canHandleToken).toSet(),
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN card without HD wallets WHEN canHandleToken THEN Robinhood, Igra and Arc are available`() {
        // Arrange
        val blockchainSupport = createColdWallet(
            firmware = FIRMWARE_4_12,
            curves = WALLET_1_CURVES,
            isTangemWallet = true,
        ).blockchainSupport(ExcludedBlockchains())

        // Act
        val actual = listOf(Blockchain.Robinhood, Blockchain.Igra, Blockchain.Arc)
            .filter(blockchainSupport::canHandleToken)

        // Assert
        assertThat(actual).containsExactly(Blockchain.Robinhood, Blockchain.Igra, Blockchain.Arc)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FirmwareFilter {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN card firmware WHEN supportedBlockchains THEN firmware-limited blockchains are filtered out`(
            model: FirmwareModel,
        ) {
            // Act
            val actual = model.wallet.blockchainSupport(ExcludedBlockchains()).supportedBlockchains

            // Assert
            assertThat(actual).containsAtLeastElementsIn(model.expectedContains)
            assertThat(actual).containsNoneIn(model.expectedNotContains)
        }

        private fun provideTestModels() = listOf(
            FirmwareModel(
                description = "Wallet v3 (firmware 3.05d)",
                wallet = createColdWallet(firmware = FIRMWARE_3_05, curves = listOf(EllipticCurve.Secp256k1)),
                expectedContains = listOf(Blockchain.Ethereum, Blockchain.Robinhood, Blockchain.Igra, Blockchain.Arc),
                expectedNotContains = listOf(Blockchain.Quai, Blockchain.Adi, Blockchain.SeiEvm),
            ),
            FirmwareModel(
                description = "Multi White (firmware 4.12d)",
                wallet = createColdWallet(firmware = FIRMWARE_4_12, curves = WALLET_1_CURVES, isTangemWallet = true),
                expectedContains = listOf(Blockchain.Ethereum, Blockchain.Robinhood, Blockchain.Igra, Blockchain.Arc),
                expectedNotContains = listOf(Blockchain.Quai, Blockchain.Adi, Blockchain.SeiEvm),
            ),
            FirmwareModel(
                description = "Wallet 2.0 with HD wallets",
                wallet = createColdWallet(firmware = FIRMWARE_6_33, curves = WALLET_2_CURVES, isTangemWallet = true),
                expectedContains = listOf(
                    Blockchain.Ethereum,
                    Blockchain.Robinhood,
                    Blockchain.Igra,
                    Blockchain.Arc,
                    Blockchain.Quai,
                    Blockchain.Adi,
                    Blockchain.SeiEvm,
                ),
                expectedNotContains = listOf(
                    Blockchain.RobinhoodTestnet,
                    Blockchain.IgraTestnet,
                    Blockchain.ArcTestnet,
                ),
            ),
        )
    }

    private fun provideTestModels() = listOf(
        SupportModel(
            description = "hot wallet",
            wallet = createHotWallet(),
            expected = SupportResult(
                supported = setOf(ETH, BTC, SOL, ADA, XCH, QUAI, POL),
                blockchains = setOf(ETH, BTC, SOL, ADA, XCH, QUAI, POL),
                tokens = setOf(ETH, SOL, ADA, QUAI, POL),
            ),
        ),
        SupportModel(
            description = "hot wallet with excluded Polygon",
            wallet = createHotWallet(),
            excludedBlockchains = createExcludedBlockchains(POL),
            expected = SupportResult(
                supported = setOf(ETH, BTC, SOL, ADA, XCH, QUAI),
                blockchains = setOf(ETH, BTC, SOL, ADA, XCH, QUAI),
                tokens = setOf(ETH, SOL, ADA, QUAI),
            ),
        ),
        SupportModel(
            description = "single-currency card below multi-wallet firmware",
            wallet = createColdWallet(firmware = FIRMWARE_3_29, curves = listOf(EllipticCurve.Secp256k1)),
            expected = SupportResult(
                supported = setOf(ETH, BTC, POL),
                blockchains = setOf(ETH, BTC, POL),
                tokens = setOf(ETH, POL),
            ),
        ),
        SupportModel(
            description = "old secp256k1-only multi-wallet",
            wallet = createColdWallet(firmware = FIRMWARE_4_12, curves = listOf(EllipticCurve.Secp256k1)),
            expected = SupportResult(
                supported = setOf(ETH, BTC, POL),
                blockchains = setOf(ETH, BTC, POL),
                tokens = setOf(ETH, POL),
            ),
        ),
        SupportModel(
            description = "Wallet 1 without ed25519 wallet",
            wallet = createColdWallet(
                firmware = FIRMWARE_4_12,
                curves = listOf(EllipticCurve.Secp256k1),
                isTangemWallet = true,
            ),
            expected = SupportResult(
                supported = setOf(ETH, BTC, SOL, ADA, XCH, HBAR, POL),
                blockchains = setOf(ETH, BTC, POL),
                tokens = setOf(ETH, POL),
            ),
        ),
        SupportModel(
            description = "Wallet 1 below Solana tokens firmware",
            wallet = createColdWallet(firmware = FIRMWARE_4_51, curves = WALLET_1_CURVES, isTangemWallet = true),
            expected = SupportResult(
                supported = setOf(ETH, BTC, SOL, ADA, XCH, HBAR, QUAI, POL),
                blockchains = setOf(ETH, BTC, SOL, ADA, HBAR, QUAI, POL),
                tokens = setOf(ETH, ADA, HBAR, QUAI, POL),
            ),
        ),
        SupportModel(
            description = "Wallet 1 with Solana tokens firmware",
            wallet = createColdWallet(firmware = FIRMWARE_4_52, curves = WALLET_1_CURVES, isTangemWallet = true),
            expected = SupportResult(
                supported = setOf(ETH, BTC, SOL, ADA, XCH, HBAR, QUAI, POL),
                blockchains = setOf(ETH, BTC, SOL, ADA, HBAR, QUAI, POL),
                tokens = setOf(ETH, SOL, ADA, HBAR, QUAI, POL),
            ),
        ),
        SupportModel(
            description = "Wallet 2 with all curves",
            wallet = createColdWallet(firmware = FIRMWARE_6_33, curves = WALLET_2_CURVES, isTangemWallet = true),
            expected = SupportResult(
                supported = setOf(ETH, BTC, SOL, ADA, XCH, HBAR, QUAI, POL),
                blockchains = setOf(ETH, BTC, SOL, ADA, XCH, HBAR, QUAI, POL),
                tokens = setOf(ETH, SOL, ADA, HBAR, QUAI, POL),
            ),
        ),
        SupportModel(
            description = "Wallet 2 without bls and ed25519 slip0010 wallets",
            wallet = createColdWallet(firmware = FIRMWARE_6_33, curves = WALLET_1_CURVES, isTangemWallet = true),
            expected = SupportResult(
                supported = setOf(ETH, BTC, SOL, ADA, XCH, HBAR, QUAI, POL),
                blockchains = setOf(ETH, BTC, ADA, QUAI, POL),
                tokens = setOf(ETH, ADA, QUAI, POL),
            ),
        ),
        SupportModel(
            description = "Wallet 2 with excluded Polygon",
            wallet = createColdWallet(firmware = FIRMWARE_6_33, curves = WALLET_2_CURVES, isTangemWallet = true),
            excludedBlockchains = createExcludedBlockchains(POL),
            expected = SupportResult(
                supported = setOf(ETH, BTC, SOL, ADA, XCH, HBAR, QUAI),
                blockchains = setOf(ETH, BTC, SOL, ADA, XCH, HBAR, QUAI),
                tokens = setOf(ETH, SOL, ADA, HBAR, QUAI),
            ),
        ),
        SupportModel(
            description = "test card below Solana tokens firmware",
            wallet = createColdWallet(
                firmware = FIRMWARE_4_51,
                curves = WALLET_1_CURVES,
                isTangemWallet = true,
                isTestCard = true,
            ),
            expected = SupportResult(
                supported = setOf(ETH_TESTNET, SOL_TESTNET),
                blockchains = setOf(ETH_TESTNET, SOL_TESTNET),
                tokens = setOf(ETH_TESTNET),
            ),
        ),
        SupportModel(
            description = "test card with Solana tokens firmware",
            wallet = createColdWallet(
                firmware = FIRMWARE_4_52,
                curves = WALLET_1_CURVES,
                isTangemWallet = true,
                isTestCard = true,
            ),
            expected = SupportResult(
                supported = setOf(ETH_TESTNET, SOL_TESTNET),
                blockchains = setOf(ETH_TESTNET, SOL_TESTNET),
                tokens = setOf(ETH_TESTNET, SOL_TESTNET),
            ),
        ),
    )

    internal data class SupportModel(
        val description: String,
        val wallet: UserWallet,
        val excludedBlockchains: ExcludedBlockchains = ExcludedBlockchains(),
        val expected: SupportResult,
    ) {
        override fun toString(): String = description
    }

    internal data class SupportResult(
        val supported: Set<Blockchain>,
        val blockchains: Set<Blockchain>,
        val tokens: Set<Blockchain>,
    )

    internal data class FirmwareModel(
        val description: String,
        val wallet: UserWallet,
        val expectedContains: List<Blockchain>,
        val expectedNotContains: List<Blockchain>,
    ) {
        override fun toString(): String = description
    }

    private fun createExcludedBlockchains(vararg blockchains: Blockchain): ExcludedBlockchains = mockk {
        every { contains(any()) } answers { firstArg<Blockchain>() in blockchains }
    }

    private fun createHotWallet(): UserWallet.Hot = UserWallet.Hot(
        name = "Hot",
        walletId = UserWalletId("012"),
        hotWalletId = HotWalletId(value = "hot", authType = HotWalletId.AuthType.NoPassword),
        wallets = emptyList(),
        isBackedUp = false,
    )

    private fun createColdWallet(
        firmware: CardDTO.FirmwareVersion,
        curves: List<EllipticCurve>,
        isTangemWallet: Boolean = false,
        isTestCard: Boolean = false,
    ): UserWallet.Cold = UserWallet.Cold(
        name = "Wallet",
        walletId = UserWalletId("011"),
        cardsInWallet = emptySet(),
        isMultiCurrency = true,
        hasBackupError = false,
        scanResponse = ScanResponse(
            card = createCard(
                firmware = firmware,
                curves = curves,
                isTangemWallet = isTangemWallet,
                isTestCard = isTestCard,
            ),
            productType = ProductType.Wallet,
            walletData = null,
        ),
    )

    private fun createCard(
        firmware: CardDTO.FirmwareVersion,
        curves: List<EllipticCurve>,
        isTangemWallet: Boolean,
        isTestCard: Boolean,
    ): CardDTO = CardDTO(
        cardId = if (isTestCard) "FF99000000000000" else "CB79000000000000",
        batchId = if (isTestCard) "99FF" else "CB79",
        cardPublicKey = ByteArray(0),
        firmwareVersion = firmware,
        manufacturer = CardDTO.Manufacturer(name = "TANGEM", manufactureDate = Date(), signature = null),
        issuer = CardDTO.Issuer(name = "TANGEM", publicKey = ByteArray(0)),
        settings = CardDTO.Settings(
            securityDelay = 0,
            maxWalletsCount = curves.size,
            isSettingAccessCodeAllowed = false,
            isSettingPasscodeAllowed = false,
            isResettingUserCodesAllowed = false,
            isLinkedTerminalEnabled = false,
            isBackupAllowed = isTangemWallet,
            supportedEncryptionModes = emptyList(),
            isFilesAllowed = false,
            isHDWalletAllowed = isTangemWallet,
            isKeysImportAllowed = firmware >= FirmwareVersion.KeysImportAvailable,
        ),
        userSettings = null,
        linkedTerminalStatus = CardDTO.LinkedTerminalStatus.Current,
        isAccessCodeSet = false,
        isPasscodeSet = null,
        supportedCurves = curves,
        wallets = curves.map { curve ->
            CardDTO.Wallet(
                publicKey = curve.name.toByteArray(),
                chainCode = null,
                curve = curve,
                settings = createWalletSettings(),
                totalSignedHashes = null,
                remainingSignatures = null,
                index = 0,
                hasBackup = false,
                derivedKeys = emptyMap(),
                extendedPublicKey = null,
            )
        },
        attestation = Attestation(
            cardKeyAttestation = Attestation.Status.Skipped,
            walletKeysAttestation = Attestation.Status.Skipped,
            firmwareAttestation = Attestation.Status.Skipped,
            cardUniquenessAttestation = Attestation.Status.Skipped,
        ),
        backupStatus = null,
    )

    private fun createWalletSettings(): CardWallet.Settings {
        // `Settings` has `(Boolean)` and `(SettingsMask)` constructors returned in no particular order
        val constructor = CardWallet.Settings::class.java.declaredConstructors.first { constructor ->
            constructor.parameterTypes.singleOrNull() == Boolean::class.javaPrimitiveType
        }
        constructor.isAccessible = true

        return requireNotNull(constructor.newInstance(false) as? CardWallet.Settings)
    }

    private companion object {

        val ETH = Blockchain.Ethereum
        val ETH_TESTNET = Blockchain.EthereumTestnet
        val BTC = Blockchain.Bitcoin
        val SOL = Blockchain.Solana
        val SOL_TESTNET = Blockchain.SolanaTestnet
        val ADA = Blockchain.Cardano
        val XCH = Blockchain.Chia
        val HBAR = Blockchain.Hedera
        val QUAI = Blockchain.Quai
        val POL = Blockchain.Polygon

        val CHECKED = listOf(ETH, ETH_TESTNET, BTC, SOL, SOL_TESTNET, ADA, XCH, HBAR, QUAI, POL)

        val WALLET_1_CURVES = listOf(EllipticCurve.Secp256k1, EllipticCurve.Ed25519)
        val WALLET_2_CURVES = listOf(
            EllipticCurve.Secp256k1,
            EllipticCurve.Ed25519,
            EllipticCurve.Bls12381G2Aug,
            EllipticCurve.Bip0340,
            EllipticCurve.Ed25519Slip0010,
        )

        val FIRMWARE_3_05 = createFirmware(major = 3, minor = 5)
        val FIRMWARE_3_29 = createFirmware(major = 3, minor = 29)
        val FIRMWARE_4_12 = createFirmware(major = 4, minor = 12)
        val FIRMWARE_4_51 = createFirmware(major = 4, minor = 51)
        val FIRMWARE_4_52 = createFirmware(major = 4, minor = 52)
        val FIRMWARE_6_33 = createFirmware(major = 6, minor = 33)

        fun createFirmware(major: Int, minor: Int) = CardDTO.FirmwareVersion(
            major = major,
            minor = minor,
            patch = 0,
            type = FirmwareVersion.FirmwareType.Release,
        )
    }
}