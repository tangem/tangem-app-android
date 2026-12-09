package com.tangem.data.polymarket.signing

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumUtils
import com.tangem.blockchain.common.TransactionSigner
import com.tangem.blockchain.common.Wallet
import com.tangem.common.CompletionResult
import com.tangem.common.card.EllipticCurve
import com.tangem.common.core.TangemSdkError
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.crypto.hdWallet.bip32.ExtendedPublicKey
import com.tangem.data.polymarket.builder.PolymarketErc7739SignatureBuilder
import com.tangem.data.polymarket.builder.PolymarketOrderTypedDataBuilder
import com.tangem.data.polymarket.builder.PolymarketTypedDataBuilder
import com.tangem.data.polymarket.derivation.PolymarketAddressFactory
import com.tangem.data.wallets.hot.TangemHotWalletSigner
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncStrict
import com.tangem.domain.models.scan.ProductType
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.derivation.POLYMARKET_OWNER_DERIVATION_PATH
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketExchangeDomain
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderDraft
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyEnvelope
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.signing.PolymarketApprovalsPayload
import com.tangem.domain.polymarket.signing.PredictionOrderPayload
import com.tangem.domain.wallets.derivations.DerivationsRepository
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.utils.extensions.hexToBytes
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.web3j.crypto.ECKeyPair
import org.web3j.crypto.Sign
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultPolymarketTypedDataSignerTest {

    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val derivationsRepository: DerivationsRepository = mockk()
    private val cardSdkConfigRepository: CardSdkConfigRepository = mockk()
    private val hotSignerFactory: TangemHotWalletSigner.Factory = mockk()
    private val transactionSigner: TransactionSigner = mockk()
    private val dispatchers = TestingCoroutineDispatcherProvider()

    private val sessionKeyStore: PolymarketSessionKeyStore = mockk()

    private val signer = DefaultPolymarketTypedDataSigner(
        userWalletsListRepository = userWalletsListRepository,
        derivationsRepository = derivationsRepository,
        cardSdkConfigRepository = cardSdkConfigRepository,
        hotSignerFactory = hotSignerFactory,
        digestFactory = PolymarketDigestFactory(),
        formatter = PolymarketSignatureFormatter(),
        sessionKeyStore = sessionKeyStore,
        dispatchers = dispatchers,
    )

    private val userWalletId = UserWalletId("011")
    private val path = DerivationPath(POLYMARKET_OWNER_DERIVATION_PATH)
    private val seedKey = "02AABB".hexToBytes()
    private val seedKeyBAK = ByteArrayKey(seedKey)

    private val ownerKey = ExtendedPublicKey(
        publicKey = "0279BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798".hexToBytes(),
        chainCode = "00".repeat(CHAIN_CODE_SIZE).hexToBytes(),
    )

    private val approvals = PolymarketApprovalsPayload(
        depositWalletAddress = "0xfAeA0f08159fcF2f573fE24E9E989B0d48f7651B",
        nonce = "0",
        deadline = "1735690200",
        calls = listOf(
            PolymarketApprovalCall(
                target = "0xC011a7E12a19f7B1f670d46F03B03f3342E82DFB",
                value = "0",
                data = "0x095ea7b3",
            ),
        ),
    )

    @BeforeEach
    fun setup() {
        clearMocks(
            userWalletsListRepository,
            derivationsRepository,
            cardSdkConfigRepository,
            hotSignerFactory,
            transactionSigner,
            sessionKeyStore,
        )
        mockkStatic(UserWalletsListRepository::getSyncStrict)
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(UserWalletsListRepository::getSyncStrict)
    }

    private fun coldWallet(hasSecpWallet: Boolean = true): UserWallet.Cold {
        val cardWallet = mockk<com.tangem.domain.models.scan.CardDTO.Wallet> {
            every { curve } returns EllipticCurve.Secp256k1
            every { publicKey } returns seedKey
        }
        return mockk {
            every { walletId } returns userWalletId
            every { scanResponse } returns mockk(relaxed = true) {
                every { productType } returns ProductType.Wallet2
                every { card } returns mockk(relaxed = true) {
                    every { wallets } returns if (hasSecpWallet) listOf(cardWallet) else emptyList()
                    every { cardId } returns "CB79"
                    every { backupStatus } returns null
                }
            }
        }
    }

    private fun stubDerivedKey(present: Boolean = true) {
        coEvery { derivationsRepository.getExistingDerivedKeys(userWalletId, seedKeyBAK) } returns
            if (present) ExtendedPublicKeysMap(mapOf(path to ownerKey)) else ExtendedPublicKeysMap(emptyMap())
    }

    private fun stubColdSigner() {
        every { cardSdkConfigRepository.getCommonSigner(any(), any(), userWalletId) } returns transactionSigner
    }

    private fun sign(hash: ByteArray): ByteArray {
        val signature = Sign.signMessage(hash, ECKeyPair.create(OWNER_PRIVATE_KEY), false)
        return signature.r + signature.s
    }

    @Test
    fun `GIVEN a cold wallet WHEN signRelayedBatch THEN signs one hash with the card signer`() = runTest {
        // Arrange
        every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet()
        stubDerivedKey()
        stubColdSigner()
        val hashes = slot<List<ByteArray>>()
        coEvery { transactionSigner.sign(capture(hashes), any()) } answers {
            CompletionResult.Success(hashes.captured.map { sign(it) })
        }

        // Act
        val result = signer.signRelayedBatch(userWalletId, approvals)

        // Assert
        assertThat(result.isRight()).isTrue()
        assertThat(hashes.captured).hasSize(1)
        coVerify(exactly = 1) { transactionSigner.sign(any<List<ByteArray>>(), any()) }
        verify(exactly = 1) { cardSdkConfigRepository.getCommonSigner(cardId = "CB79", twinKey = null, userWalletId) }
    }

    @Test
    fun `GIVEN a batch WHEN signRelayedBatch THEN formats the signature over the batch digest`() = runTest {
        // Arrange
        every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet()
        stubDerivedKey()
        stubColdSigner()
        val hashes = slot<List<ByteArray>>()
        val publicKey = slot<Wallet.PublicKey>()
        coEvery { transactionSigner.sign(capture(hashes), capture(publicKey)) } answers {
            CompletionResult.Success(hashes.captured.map { sign(it) })
        }

        // Act
        val result = signer.signRelayedBatch(userWalletId, approvals)

        // Assert
        val expectedBatchDigest = EthereumUtils.makeTypedDataHash(
            PolymarketTypedDataBuilder.buildApprovalsBatch(
                depositWallet = approvals.depositWalletAddress,
                nonce = approvals.nonce,
                deadline = approvals.deadline,
                calls = approvals.calls,
            ),
        )
        assertThat(hashes.captured.single()).isEqualTo(expectedBatchDigest)
        assertThat(result.getOrNull()).isEqualTo(
            PolymarketSignatureFormatter().format(sign(expectedBatchDigest), expectedBatchDigest, publicKey.captured),
        )
    }

    @Test
    fun `GIVEN signing key WHEN signRelayedBatch THEN passes seed key and owner path`() = runTest {
        // Arrange
        every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet()
        stubDerivedKey()
        stubColdSigner()
        val hashes = slot<List<ByteArray>>()
        val publicKey = slot<Wallet.PublicKey>()
        coEvery { transactionSigner.sign(capture(hashes), capture(publicKey)) } answers {
            CompletionResult.Success(hashes.captured.map { sign(it) })
        }

        // Act
        signer.signRelayedBatch(userWalletId, approvals)

        // Assert
        assertThat(publicKey.captured.seedKey).isEqualTo(seedKey)
        assertThat(publicKey.captured.derivationPath).isEqualTo(path)
        assertThat(publicKey.captured.blockchainKey).isEqualTo(ownerKey.publicKey)
    }

    @Test
    fun `GIVEN owner key not derived WHEN signRelayedBatch THEN returns NotDerived`() = runTest {
        // Arrange
        every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet()
        stubDerivedKey(present = false)

        // Act
        val result = signer.signRelayedBatch(userWalletId, approvals)

        // Assert
        assertThat(result).isEqualTo(PolymarketSigningError.NotDerived.left())
    }

    @Test
    fun `GIVEN wallet without secp256k1 key WHEN signRelayedBatch THEN returns MissingWallet`() = runTest {
        // Arrange
        every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet(hasSecpWallet = false)

        // Act
        val result = signer.signRelayedBatch(userWalletId, approvals)

        // Assert
        assertThat(result).isEqualTo(PolymarketSigningError.MissingWallet.left())
    }

    @Test
    fun `GIVEN signer returns no signatures WHEN signRelayedBatch THEN returns Unknown`() = runTest {
        // Arrange
        every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet()
        stubDerivedKey()
        stubColdSigner()
        coEvery { transactionSigner.sign(any<List<ByteArray>>(), any()) } returns
            CompletionResult.Success(emptyList())

        // Act
        val result = signer.signRelayedBatch(userWalletId, approvals)

        // Assert
        assertThat(result).isEqualTo(PolymarketSigningError.Unknown.left())
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN signing fails WHEN signRelayedBatch THEN maps the error`(model: SigningFailureModel) = runTest {
        // Arrange
        every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet()
        stubDerivedKey()
        stubColdSigner()
        coEvery { transactionSigner.sign(any<List<ByteArray>>(), any()) } returns
            CompletionResult.Failure(model.error)

        // Act
        val result = signer.signRelayedBatch(userWalletId, approvals)

        // Assert
        assertThat(result).isEqualTo(model.expected.left())
    }

    internal data class SigningFailureModel(val error: TangemSdkError, val expected: PolymarketSigningError)

    @Test
    fun `GIVEN hot wallet WHEN signRelayedBatch THEN uses the hot signer`() = runTest {
        // Arrange
        val hotWallet = mockk<UserWallet.Hot> {
            every { walletId } returns userWalletId
            every { wallets } returns listOf(
                com.tangem.domain.models.MobileWallet(
                    publicKey = seedKey,
                    chainCode = null,
                    curve = EllipticCurve.Secp256k1,
                    derivedKeys = emptyMap(),
                ),
            )
        }
        val hotSigner = mockk<TangemHotWalletSigner>()
        every { userWalletsListRepository.getSyncStrict(userWalletId) } returns hotWallet
        every { hotSignerFactory.create(hotWallet) } returns hotSigner
        stubDerivedKey()
        val hashes = slot<List<ByteArray>>()
        coEvery { hotSigner.sign(capture(hashes), any()) } answers {
            CompletionResult.Success(hashes.captured.map { sign(it) })
        }

        // Act
        val result = signer.signRelayedBatch(userWalletId, approvals)

        // Assert
        assertThat(result.isRight()).isTrue()
        coVerify(exactly = 1) { hotSigner.sign(any<List<ByteArray>>(), any()) }
        coVerify(exactly = 0) { cardSdkConfigRepository.getCommonSigner(any(), any(), any()) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SignOrder {

        @Test
        fun `GIVEN an order payload WHEN signOrder THEN the owner key signs the nested ERC-7739 digest`() = runTest {
            // Arrange
            arrangeSigning()
            val hashes = slot<List<ByteArray>>()
            coEvery { transactionSigner.sign(capture(hashes), any()) } answers {
                CompletionResult.Success(hashes.captured.map { sign(it) })
            }

            // Act
            val result = signer.signOrder(userWalletId, orderPayload())

            // Assert
            val expectedDigest = PolymarketErc7739SignatureBuilder.digest(
                structHash = PolymarketOrderTypedDataBuilder.hashStruct(result.getOrNull()!!.order),
                domain = PolymarketExchangeDomain.CTF,
                depositWalletAddress = DEPOSIT_WALLET,
            )
            assertThat(hashes.captured).hasSize(1)
            assertThat(hashes.captured.single()).isEqualTo(expectedDigest)
        }

        @Test
        fun `GIVEN an order payload WHEN signOrder THEN both parties are the deposit wallet`() = runTest {
            // Arrange
            arrangeSigning()
            stubSuccessfulSigning()

            // Act
            val result = signer.signOrder(userWalletId, orderPayload())

            // Assert
            val order = result.getOrNull()!!.order
            assertThat(order.maker).isEqualTo(DEPOSIT_WALLET)
            assertThat(order.signer).isEqualTo(DEPOSIT_WALLET)
            assertThat(order.signer).isNotEqualTo(PolymarketAddressFactory().createAddress(ownerKey))
            assertThat(order.signatureType).isEqualTo(PolymarketContracts.SIGNATURE_TYPE_DEPOSIT_WALLET)
        }

        @Test
        fun `GIVEN an order payload WHEN signOrder THEN the signature is the wrapped one and not the bare inner`() =
            runTest {
                // Arrange
                arrangeSigning()
                val hashes = slot<List<ByteArray>>()
                val publicKey = slot<Wallet.PublicKey>()
                coEvery { transactionSigner.sign(capture(hashes), capture(publicKey)) } answers {
                    CompletionResult.Success(hashes.captured.map { sign(it) })
                }

                // Act
                val result = signer.signOrder(userWalletId, orderPayload())

                // Assert
                val digest = hashes.captured.single()
                val inner = PolymarketSignatureFormatter().format(sign(digest), digest, publicKey.captured)
                val expected = PolymarketErc7739SignatureBuilder.wrap(
                    innerSignature = inner,
                    structHash = PolymarketOrderTypedDataBuilder.hashStruct(result.getOrNull()!!.order),
                    domain = PolymarketExchangeDomain.CTF,
                )
                assertThat(result.getOrNull()!!.signature).isEqualTo(expected)
                assertThat(result.getOrNull()!!.signature).isNotEqualTo(inner)
            }

        @ParameterizedTest
        @MethodSource("provideExchangeDomains")
        fun `GIVEN an order payload WHEN signOrder THEN the signed order carries its EIP-712 hash`(
            domain: PolymarketExchangeDomain,
        ) = runTest {
            // Arrange
            arrangeSigning()
            stubSuccessfulSigning()

            // Act
            val result = signer.signOrder(userWalletId, orderPayload(domain))

            // Assert
            val signedOrder = result.getOrNull()!!
            assertThat(signedOrder.orderHash).isEqualTo(
                PolymarketOrderTypedDataBuilder.orderHash(order = signedOrder.order, domain = domain),
            )
        }

        private fun provideExchangeDomains(): List<PolymarketExchangeDomain> = EXCHANGE_DOMAINS

        @Test
        fun `GIVEN a millisecond timestamp WHEN signOrder THEN the order carries it without rescaling`() = runTest {
            // Arrange
            arrangeSigning()
            stubSuccessfulSigning()

            // Act
            val result = signer.signOrder(userWalletId, orderPayload())

            // Assert
            assertThat(result.getOrNull()!!.order.timestampMillis).isEqualTo(TIMESTAMP_MILLIS)
        }

        @Test
        fun `GIVEN the quote's legs WHEN signOrder THEN they are signed verbatim`() = runTest {
            // Arrange
            arrangeSigning()
            stubSuccessfulSigning()

            // Act
            val result = signer.signOrder(userWalletId, orderPayload())

            // Assert
            val order = result.getOrNull()!!.order
            assertThat(order.makerAmount).isEqualTo(BigInteger("72000000"))
            assertThat(order.takerAmount).isEqualTo(BigInteger("97959180"))
            assertThat(order.side).isEqualTo(PredictionOrderSide.BUY)
        }

        @Test
        fun `GIVEN the user cancels WHEN signOrder THEN the cancellation is not reported as a failure`() = runTest {
            // Arrange
            arrangeSigning()
            coEvery { transactionSigner.sign(any<List<ByteArray>>(), any()) } returns
                CompletionResult.Failure(TangemSdkError.UserCancelled())

            // Act
            val result = signer.signOrder(userWalletId, orderPayload())

            // Assert
            assertThat(result).isEqualTo(PolymarketSigningError.UserCancelled.left())
        }

        @Test
        fun `GIVEN owner key not derived WHEN signOrder THEN nothing is signed`() = runTest {
            // Arrange
            every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet()
            stubDerivedKey(present = false)

            // Act
            val result = signer.signOrder(userWalletId, orderPayload())

            // Assert
            assertThat(result).isEqualTo(PolymarketSigningError.NotDerived.left())
            coVerify(exactly = 0) { transactionSigner.sign(any<List<ByteArray>>(), any()) }
        }

        private fun arrangeSigning() {
            every { userWalletsListRepository.getSyncStrict(userWalletId) } returns coldWallet()
            stubDerivedKey()
            stubColdSigner()
        }

        private fun stubSuccessfulSigning() {
            val hashes = slot<List<ByteArray>>()
            coEvery { transactionSigner.sign(capture(hashes), any()) } answers {
                CompletionResult.Success(hashes.captured.map { sign(it) })
            }
        }

        private fun orderPayload(
            domain: PolymarketExchangeDomain = PolymarketExchangeDomain.CTF,
        ): PredictionOrderPayload = PredictionOrderPayload(
            draft = PredictionOrderDraft(
                tokenId = "1116017998421700000000000000000000000000000000000000000000000000047",
                domain = domain,
                side = PredictionOrderSide.BUY,
                makerAmount = BigInteger("72000000"),
                takerAmount = BigInteger("97959180"),
                takerAmountQuantum = BigInteger.ONE,
                worstCasePrice = BigDecimal("0.735"),
                builderCode = "0x00000000000000000000000000000000000000000000000000000000000000aa",
            ),
            depositWalletAddress = DEPOSIT_WALLET,
            salt = 1_234_567_890L,
            timestampMillis = TIMESTAMP_MILLIS,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SignOrderWithSessionKey {

        @Test
        fun `GIVEN the held session key WHEN signOrderWithSessionKey THEN the key signs the ERC-7739 digest`() =
            runTest {
                // Arrange
                val digest = slot<ByteArray>()
                coEvery { sessionKeyStore.sign(userWalletId, SESSION_KEY, capture(digest)) } returns
                    SESSION_SIGNATURE.right()

                // Act
                val result = signer.signOrderWithSessionKey(userWalletId, SESSION_KEY, sessionOrderPayload())

                // Assert
                val order = result.getOrNull()!!.order
                val expectedDigest = PolymarketErc7739SignatureBuilder.digest(
                    structHash = PolymarketOrderTypedDataBuilder.hashStruct(order),
                    domain = PolymarketExchangeDomain.CTF,
                    depositWalletAddress = DEPOSIT_WALLET,
                )
                assertThat(digest.captured).isEqualTo(expectedDigest)
                assertThat(order.maker).isEqualTo(DEPOSIT_WALLET)
                assertThat(order.signer).isEqualTo(DEPOSIT_WALLET)
                assertThat(order.signatureType).isEqualTo(PolymarketContracts.SIGNATURE_TYPE_DEPOSIT_WALLET)
                coVerify(exactly = 0) { transactionSigner.sign(any<List<ByteArray>>(), any()) }
            }

        @Test
        fun `GIVEN the held session key WHEN signOrderWithSessionKey THEN the wrapped signature is enveloped`() =
            runTest {
                // Arrange
                coEvery { sessionKeyStore.sign(userWalletId, SESSION_KEY, any()) } returns SESSION_SIGNATURE.right()

                // Act
                val result = signer.signOrderWithSessionKey(userWalletId, SESSION_KEY, sessionOrderPayload())

                // Assert
                val signedOrder = result.getOrNull()!!
                val wrapped = PolymarketErc7739SignatureBuilder.wrap(
                    innerSignature = "0x" + "11".repeat(n = 65),
                    structHash = PolymarketOrderTypedDataBuilder.hashStruct(signedOrder.order),
                    domain = PolymarketExchangeDomain.CTF,
                )
                val expected = PolymarketSessionKeyEnvelope
                    .wrap(depositWalletSignature = wrapped, sessionKeyAddress = SESSION_KEY)
                    .getOrNull()
                assertThat(signedOrder.signature).isEqualTo(expected)
            }

        @ParameterizedTest
        @MethodSource("provideExchangeDomains")
        fun `GIVEN the held session key WHEN signOrderWithSessionKey THEN the signed order carries its EIP-712 hash`(
            domain: PolymarketExchangeDomain,
        ) = runTest {
            // Arrange
            coEvery { sessionKeyStore.sign(userWalletId, SESSION_KEY, any()) } returns SESSION_SIGNATURE.right()

            // Act
            val result = signer.signOrderWithSessionKey(userWalletId, SESSION_KEY, sessionOrderPayload(domain))

            // Assert
            val signedOrder = result.getOrNull()!!
            assertThat(signedOrder.orderHash).isEqualTo(
                PolymarketOrderTypedDataBuilder.orderHash(order = signedOrder.order, domain = domain),
            )
        }

        private fun provideExchangeDomains(): List<PolymarketExchangeDomain> = EXCHANGE_DOMAINS

        @Test
        fun `GIVEN another key is held WHEN signOrderWithSessionKey THEN the store refuses and reports KeyMissing`() =
            runTest {
                // Arrange
                coEvery { sessionKeyStore.sign(userWalletId, SESSION_KEY, any()) } returns
                    PolymarketSessionKeyError.KeyMissing.left()

                // Act
                val result = signer.signOrderWithSessionKey(userWalletId, SESSION_KEY, sessionOrderPayload())

                // Assert
                assertThat(result).isEqualTo(
                    PolymarketSigningError.SessionKey(PolymarketSessionKeyError.KeyMissing).left(),
                )
                coVerify(exactly = 0) { sessionKeyStore.heldAddress(any()) }
            }

        @Test
        fun `GIVEN the key cannot sign WHEN signOrderWithSessionKey THEN reports the session key error`() = runTest {
            // Arrange
            val error = PolymarketSessionKeyError.Failure(IllegalStateException("keystore"))
            coEvery { sessionKeyStore.sign(userWalletId, SESSION_KEY, any()) } returns error.left()

            // Act
            val result = signer.signOrderWithSessionKey(userWalletId, SESSION_KEY, sessionOrderPayload())

            // Assert
            assertThat(result).isEqualTo(PolymarketSigningError.SessionKey(error).left())
        }

        private fun sessionOrderPayload(
            domain: PolymarketExchangeDomain = PolymarketExchangeDomain.CTF,
        ): PredictionOrderPayload = PredictionOrderPayload(
            draft = PredictionOrderDraft(
                tokenId = "1116017998421700000000000000000000000000000000000000000000000000047",
                domain = domain,
                side = PredictionOrderSide.BUY,
                makerAmount = BigInteger("72000000"),
                takerAmount = BigInteger("97959180"),
                takerAmountQuantum = BigInteger.ONE,
                worstCasePrice = BigDecimal("0.735"),
                builderCode = "0x00000000000000000000000000000000000000000000000000000000000000aa",
            ),
            depositWalletAddress = DEPOSIT_WALLET,
            salt = 1_234_567_890L,
            timestampMillis = TIMESTAMP_MILLIS,
        )
    }

    private fun provideTestModels() = listOf(
        SigningFailureModel(TangemSdkError.UserCancelled(), PolymarketSigningError.UserCancelled),
        SigningFailureModel(TangemSdkError.WalletNotFound(), PolymarketSigningError.MissingWallet),
        SigningFailureModel(TangemSdkError.MissingPreflightRead(), PolymarketSigningError.CardError),
    )

    private companion object {
        val EXCHANGE_DOMAINS = listOf(
            PolymarketExchangeDomain.CTF,
            PolymarketExchangeDomain.NEG_RISK_CTF,
            PolymarketExchangeDomain.EXCHANGE_V3,
        )

        const val CHAIN_CODE_SIZE = 32
        const val TIMESTAMP_MILLIS = 1_787_300_000_000L
        const val DEPOSIT_WALLET = "0x5A057dc6394196fBa51D84457DA3FB8FA241Fc20"
        val OWNER_PRIVATE_KEY: BigInteger = BigInteger.ONE
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000001"
        val SESSION_SIGNATURE: ByteArray = "11".repeat(n = 65).hexToBytes()
    }
}