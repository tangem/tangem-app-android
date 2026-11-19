package com.tangem.feature.swap.domain.fee

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.solana.SolanaTransactionHelper
import com.tangem.blockchain.blockchains.solana.gasless.SolanaGaslessSimulation
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.account.status.usecase.GetFeePaidCryptoCurrencyStatusSyncUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.quote.QuoteStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.quotes.QuotesRepository
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.SolanaGaslessTransactionRepository
import com.tangem.domain.transaction.error.SolanaGaslessError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.feature.swap.domain.buildSwapCurrencyStatus
import com.tangem.feature.swap.domain.buildSwapProvider
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.features.swap.SwapFeatureToggles
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.math.BigInteger
import java.util.Base64

/**
 * Unit tests for [SolanaGaslessSwapResolver].
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SolanaGaslessSwapResolverTest {

    private val solanaNetwork = Blockchain.Solana.toNetworkId()
    private val ethNetwork = Blockchain.Ethereum.toNetworkId()

    private val swapFeatureToggles: SwapFeatureToggles = mockk()
    private val solanaGaslessTransactionRepository: SolanaGaslessTransactionRepository = mockk()
    private val getFeePaidCryptoCurrencyStatusSyncUseCase: GetFeePaidCryptoCurrencyStatusSyncUseCase = mockk()
    private val quotesRepository: QuotesRepository = mockk()

    private val liFi = buildSwapProvider(providerId = "li-fi")
    private val jupiter = buildSwapProvider(providerId = "jupiter")
    private val changeNow = buildSwapProvider(type = ExchangeProviderType.CEX, providerId = "changenow")
    private val depositTransfer: TransactionData.Uncompiled = mockk()

    // Recreated per test: the resolver caches its last resolution
    private lateinit var sut: SolanaGaslessSwapResolver

    @BeforeEach
    fun setup() {
        sut = createResolver()
        clearMocks(
            swapFeatureToggles,
            solanaGaslessTransactionRepository,
            getFeePaidCryptoCurrencyStatusSyncUseCase,
            quotesRepository,
        )
        every { swapFeatureToggles.isSolanaGaslessEnabled } returns true
        coEvery { quotesRepository.getMultiQuoteSyncOrNull(any()) } returns setOf(usdQuote(BigDecimal.ONE))
        every { swapFeatureToggles.isSolanaGaslessRentEnabled } returns false
        every { swapFeatureToggles.isSolanaGaslessMinSwapAmountEnabled } returns true
        coEvery {
            solanaGaslessTransactionRepository.simulate(
                userWalletId = any(), network = any(), transactionData = any(), feePayer = any(),
                sponsorsRent = any(),
            )
        } returns Result.Success(SolanaGaslessSimulation.Succeeded)
    }

    @Test
    fun `GIVEN toggle disabled WHEN resolveSponsorship THEN returns null and getFeePayer is not called`() = runTest {
        // Arrange
        every { swapFeatureToggles.isSolanaGaslessEnabled } returns false
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { solanaGaslessTransactionRepository.getFeePayer() }
    }

    @Test
    fun `GIVEN network is not Solana WHEN resolveSponsorship THEN returns null`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = false)
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN from currency is the SOL coin WHEN resolveSponsorship THEN returns null`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = true)
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN message exceeds gasless size limit WHEN resolveSponsorship THEN returns null`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_TOO_BIG))

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN getFeePayer returns Unauthorized WHEN resolveSponsorship THEN returns null`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns SolanaGaslessError.Unauthorized.left()

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN same quote resolved before WHEN resolveSponsorship THEN service and node are not asked again`() =
        runTest {
            // Arrange
            val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
                .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
            val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
            coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
            sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

            // Act
            val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

            // Assert
            assertThat(actual).isEqualTo(sponsorship(from))
            coVerify(exactly = 1) { solanaGaslessTransactionRepository.getFeePayer() }
            coVerify(exactly = 1) {
                solanaGaslessTransactionRepository.simulate(
                    userWalletId = any(),
                    network = any(),
                    transactionData = any(),
                    feePayer = any(),
                    sponsorsRent = any(),
                )
            }
        }

    @Test
    fun `GIVEN quote too big resolved before WHEN resolveSponsorship for the same quote THEN tx is not parsed again`() =
        runTest {
            // Arrange
            val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
                .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
            val swapData = buildDexSwapData(message = providerMessage(size = SIZE_TOO_BIG))
            mockkObject(SolanaTransactionHelper)
            try {
                sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

                // Act
                val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

                // Assert
                assertThat(actual).isNull()
                verify(exactly = 1) { SolanaTransactionHelper.requiredSignerCount(any()) }
            } finally {
                unmockkObject(SolanaTransactionHelper)
            }
        }

    @Test
    fun `GIVEN getFeePayer failed before WHEN resolveSponsorship for the same quote THEN service is asked again`() =
        runTest {
            // Arrange
            val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
                .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
            val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
            coEvery { solanaGaslessTransactionRepository.getFeePayer() } returnsMany listOf(
                SolanaGaslessError.Unauthorized.left(),
                "FeePayer".right(),
            )
            sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

            // Act
            val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

            // Assert
            assertThat(actual).isEqualTo(sponsorship(from))
        }

    @Test
    fun `GIVEN quote carries a bridge fee WHEN resolveSponsorship THEN returns null and getFeePayer is not called`() =
        runTest {
            // Arrange
            val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            val swapData = buildDexSwapData(
                message = providerMessage(size = SIZE_FITS),
                otherNativeFeeWei = BigDecimal("5000"),
            )

            // Act
            val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

            // Assert
            assertThat(actual).isNull()
            coVerify(exactly = 0) { solanaGaslessTransactionRepository.getFeePayer() }
        }

    @Test
    fun `GIVEN LI_FI quote WHEN resolveSponsorship THEN returns null and getFeePayer is not called`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))

        // Act
        val actual = sut.resolveSponsorship(from, liFi, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { solanaGaslessTransactionRepository.getFeePayer() }
    }

    @Test
    fun `GIVEN everything fits WHEN resolveSponsorship THEN returns the sponsorship`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isEqualTo(sponsorship(from))
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN rent toggle WHEN resolveSponsorship THEN simulates with sponsorsRent and returns it`(
        isRentEnabled: Boolean,
    ) = runTest {
        // Arrange
        every { swapFeatureToggles.isSolanaGaslessRentEnabled } returns isRentEnabled
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isEqualTo(sponsorship(from, isRentSponsored = isRentEnabled))
        coVerify(exactly = 1) {
            solanaGaslessTransactionRepository.simulate(
                userWalletId = any(),
                network = any(),
                transactionData = any(),
                feePayer = "FeePayer",
                sponsorsRent = isRentEnabled,
            )
        }
    }

    @Test
    fun `GIVEN same quote resolved before WHEN rent toggle flips THEN resolves again with the new rent sponsorship`() =
        runTest {
            // Arrange
            val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
                .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
            val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
            coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
            sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)
            every { swapFeatureToggles.isSolanaGaslessRentEnabled } returns true

            // Act
            val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

            // Assert
            assertThat(actual).isEqualTo(sponsorship(from, isRentSponsored = true))
            coVerify(exactly = 1) {
                solanaGaslessTransactionRepository.simulate(
                    userWalletId = any(),
                    network = any(),
                    transactionData = any(),
                    feePayer = "FeePayer",
                    sponsorsRent = true,
                )
            }
        }

    @Test
    fun `GIVEN simulation fails WHEN resolveSponsorship THEN returns null`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
        coEvery {
            solanaGaslessTransactionRepository.simulate(
                userWalletId = any(), network = any(), transactionData = any(), feePayer = "FeePayer",
                sponsorsRent = any(),
            )
        } returns Result.Success(SolanaGaslessSimulation.Failed(error = "InsufficientFundsForRent", logs = emptyList()))

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
    }

    @ParameterizedTest
    @MethodSource("provideUnavailableSimulations")
    fun `GIVEN simulation unavailable WHEN resolveSponsorship THEN returns the sponsorship`(
        simulation: Result<SolanaGaslessSimulation>?,
    ) = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
        coEvery {
            solanaGaslessTransactionRepository.simulate(
                userWalletId = any(), network = any(), transactionData = any(), feePayer = any(),
                sponsorsRent = any(),
            )
        } returns simulation

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isEqualTo(sponsorship(from))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN wallet type and message size WHEN resolveSponsorship THEN offered within the wallet's limit`(
        model: SizeLimitModel,
    ) = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = model.userWallet)
        val swapData = buildDexSwapData(message = providerMessage(size = model.messageSize))
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isEqualTo(if (model.isOffered) sponsorship(from) else null)
    }

    @Test
    fun `GIVEN provider tx needs a second signer WHEN resolveSponsorship THEN returns null`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS, signerCount = 2), signerCount = 2)
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { solanaGaslessTransactionRepository.getFeePayer() }
    }

    @Test
    fun `GIVEN CEX provider WHEN resolveSponsorship THEN fee-only sponsorship offered without simulation`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()

        // Act
        val actual = sut.resolveSponsorship(from, changeNow, swapData = null, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isEqualTo(feeOnlySponsorship(from))
        coVerify(exactly = 0) {
            solanaGaslessTransactionRepository.simulate(any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `GIVEN toggle disabled WHEN resolveSponsorship for CEX provider THEN returns null`() = runTest {
        // Arrange
        every { swapFeatureToggles.isSolanaGaslessEnabled } returns false
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)

        // Act
        val actual = sut.resolveSponsorship(from, changeNow, swapData = null, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { solanaGaslessTransactionRepository.getFeePayer() }
    }

    @ParameterizedTest
    @MethodSource("provideMinAmountModels")
    fun `GIVEN amount worth in USD WHEN resolveSponsorship THEN sponsored only from the minimum`(
        model: MinAmountModel,
    ) = runTest {
        // Arrange
        coEvery { quotesRepository.getMultiQuoteSyncOrNull(any()) } returns setOf(usdQuote(model.fiatRateUSD))
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
        val swapData = buildDexSwapData(
            message = providerMessage(size = SIZE_FITS),
        ).takeIf { model.provider == jupiter }

        // Act
        val actual = sut.resolveSponsorship(from, model.provider, swapData, fromAmount = model.fromAmount)

        // Assert
        val expected = when {
            !model.isSponsored -> null
            model.provider == changeNow -> feeOnlySponsorship(from)
            else -> sponsorship(from)
        }
        assertThat(actual).isEqualTo(expected)
    }

    @ParameterizedTest
    @MethodSource("provideMissingUsdQuotes")
    fun `GIVEN no USD rate WHEN resolveSponsorship THEN returns null and getFeePayer is not called`(
        quotes: Set<QuoteStatus>?,
    ) = runTest {
        // Arrange
        coEvery { quotesRepository.getMultiQuoteSyncOrNull(any()) } returns quotes
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { solanaGaslessTransactionRepository.getFeePayer() }
    }

    @Test
    fun `GIVEN quote sponsored at the minimum WHEN rate drops before send THEN same quote stays sponsored`() =
        runTest {
            // Arrange
            coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
            val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
                .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
            val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
            sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)
            coEvery { quotesRepository.getMultiQuoteSyncOrNull(any()) } returns setOf(usdQuote(BigDecimal("0.5")))

            // Act
            val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

            // Assert
            assertThat(actual).isEqualTo(sponsorship(from))
        }

    @Test
    fun `GIVEN no USD rate at first ask WHEN rate arrives for the same quote THEN sponsored`() = runTest {
        // Arrange
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
        coEvery { quotesRepository.getMultiQuoteSyncOrNull(any()) } returns setOf(usdQuote(BigDecimal.ZERO))
        sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)
        coEvery { quotesRepository.getMultiQuoteSyncOrNull(any()) } returns setOf(usdQuote(BigDecimal.ONE))

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = AMOUNT_AT_MIN)

        // Assert
        assertThat(actual).isEqualTo(sponsorship(from))
    }

    @Test
    fun `GIVEN min amount toggle disabled WHEN resolveSponsorship below the minimum THEN sponsored`() = runTest {
        // Arrange
        every { swapFeatureToggles.isSolanaGaslessMinSwapAmountEnabled } returns false
        coEvery { quotesRepository.getMultiQuoteSyncOrNull(any()) } returns null
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
        val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))

        // Act
        val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = BigDecimal.ONE)

        // Assert
        assertThat(actual).isEqualTo(sponsorship(from))
        coVerify(exactly = 0) { quotesRepository.getMultiQuoteSyncOrNull(any()) }
    }

    @Test
    fun `GIVEN quote refused below the minimum WHEN min amount toggle switched off THEN same quote sponsored`() =
        runTest {
            // Arrange
            coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
            val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
                .copy(userWallet = mockk<UserWallet.Hot>(relaxed = true))
            val swapData = buildDexSwapData(message = providerMessage(size = SIZE_FITS))
            sut.resolveSponsorship(from, jupiter, swapData, fromAmount = BigDecimal.ONE)
            every { swapFeatureToggles.isSolanaGaslessMinSwapAmountEnabled } returns false

            // Act
            val actual = sut.resolveSponsorship(from, jupiter, swapData, fromAmount = BigDecimal.ONE)

            // Assert
            assertThat(actual).isEqualTo(sponsorship(from))
        }

    @Test
    fun `GIVEN deposit transfer simulates WHEN resolveTransferSponsorship THEN returns fee-only sponsorship`() =
        runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
        val userWalletId = from.userWalletId
        val network = from.currency.network
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()

        // Act
        val actual = sut.resolveTransferSponsorship(from, depositTransfer)

        // Assert
        assertThat(actual).isEqualTo(feeOnlySponsorship(from).right())
        coVerify(exactly = 1) {
            solanaGaslessTransactionRepository.simulate(
                userWalletId = userWalletId,
                network = network,
                transactionData = depositTransfer,
                feePayer = "FeePayer",
                sponsorsRent = false,
            )
        }
    }

    @Test
    fun `GIVEN deposit transfer fails simulation WHEN resolveTransferSponsorship THEN rejected`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
        coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns "FeePayer".right()
        coEvery {
            solanaGaslessTransactionRepository.simulate(
                userWalletId = any(), network = any(), transactionData = any(), feePayer = any(), sponsorsRent = any(),
            )
        } returns Result.Success(SolanaGaslessSimulation.Failed(error = "InsufficientFundsForRent", logs = emptyList()))

        // Act
        val actual = sut.resolveTransferSponsorship(from, depositTransfer)

        // Assert
        assertThat(actual).isEqualTo(SolanaGaslessError.Rejected(code = null).left())
    }

    @Test
    fun `GIVEN fee payer unavailable WHEN resolveTransferSponsorship THEN service unavailable without simulating`() =
        runTest {
            // Arrange
            val from = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = false)
            coEvery { solanaGaslessTransactionRepository.getFeePayer() } returns SolanaGaslessError.Unauthorized.left()

            // Act
            val actual = sut.resolveTransferSponsorship(from, depositTransfer)

            // Assert
            assertThat(actual).isEqualTo(SolanaGaslessError.ServiceUnavailable(code = null).left())
            coVerify(exactly = 0) {
                solanaGaslessTransactionRepository.simulate(
                    userWalletId = any(), network = any(), transactionData = any(), feePayer = any(), sponsorsRent = any(),
                )
            }
        }

    @ParameterizedTest
    @MethodSource("provideUnsponsorableTransferModels")
    fun `GIVEN transfer not sponsorable WHEN resolveTransferSponsorship THEN unavailable without asking the service`(
        model: UnsponsorableTransferModel,
    ) = runTest {
        // Arrange
        every { swapFeatureToggles.isSolanaGaslessEnabled } returns model.isToggleEnabled
        val from = buildSwapCurrencyStatus(networkRawId = model.fromNetwork, isCoin = model.isFromCoin)

        // Act
        val actual = sut.resolveTransferSponsorship(from, depositTransfer)

        // Assert
        assertThat(actual).isEqualTo(SolanaGaslessError.ServiceUnavailable(code = null).left())
        coVerify(exactly = 0) { solanaGaslessTransactionRepository.getFeePayer() }
    }

    private fun feeOnlySponsorship(from: SwapCurrencyStatus) = GaslessProtocolData.Solana(
        feePayer = "FeePayer",
        network = from.currency.network,
        isRentSponsored = false,
    )

    data class UnsponsorableTransferModel(
        val fromNetwork: String,
        val isFromCoin: Boolean,
        val isToggleEnabled: Boolean = true,
    )

    @ParameterizedTest
    @MethodSource("provideUnsupportedProviderModels")
    fun `GIVEN LI_FI among providers WHEN excludeUnsupportedProviders THEN dropped only when only a sponsor can pay`(
        model: UnsupportedProviderModel,
    ) = runTest {
        // Arrange
        every { swapFeatureToggles.isSolanaGaslessEnabled } returns model.isToggleEnabled
        val from = buildSwapCurrencyStatus(networkRawId = model.fromNetwork, isCoin = model.isFromCoin)
        val solStatus = model.solBalance?.let { balance ->
            buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = true, amount = balance).status
        }
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns solStatus.right()

        // Act
        val actual = sut.excludeUnsupportedProviders(from.userWalletId, from.status, listOf(liFi, jupiter))

        // Assert
        val expected = if (model.isLiFiKept) listOf(liFi, jupiter) else listOf(jupiter)
        assertThat(actual).containsExactlyElementsIn(expected).inOrder()
    }

    data class UnsupportedProviderModel(
        val fromNetwork: String,
        val isFromCoin: Boolean,
        val isToggleEnabled: Boolean,
        val solBalance: BigDecimal?,
        val isLiFiKept: Boolean,
    )

    data class SizeLimitModel(val userWallet: UserWallet, val messageSize: Int, val isOffered: Boolean)

    private fun sponsorship(from: SwapCurrencyStatus, isRentSponsored: Boolean = false) = GaslessProtocolData.Solana(
        feePayer = "FeePayer",
        network = from.currency.network,
        isRentSponsored = isRentSponsored,
    )

    private fun createResolver() = SolanaGaslessSwapResolver(
        swapFeatureToggles = swapFeatureToggles,
        solanaGaslessTransactionRepository = solanaGaslessTransactionRepository,
        getFeePaidCryptoCurrencyStatusSyncUseCase = getFeePaidCryptoCurrencyStatusSyncUseCase,
        quotesRepository = quotesRepository,
    )

    private fun usdQuote(fiatRateUSD: BigDecimal) = QuoteStatus(
        rawCurrencyId = CryptoCurrency.RawID("0"),
        value = QuoteStatus.Data(
            source = StatusSource.ACTUAL,
            fiatRate = BigDecimal.ONE,
            fiatRateUSD = fiatRateUSD,
            priceChange = BigDecimal.ZERO,
        ),
    )

    private fun provideMinAmountModels() = listOf(
        MinAmountModel(provider = jupiter, fromAmount = BigDecimal("9.99"), isSponsored = false),
        MinAmountModel(provider = jupiter, fromAmount = BigDecimal("10"), isSponsored = true),
        MinAmountModel(
            provider = jupiter,
            fromAmount = BigDecimal("1"),
            fiatRateUSD = BigDecimal("12"),
            isSponsored = true,
        ),
        MinAmountModel(provider = changeNow, fromAmount = BigDecimal("9.99"), isSponsored = false),
        MinAmountModel(provider = changeNow, fromAmount = BigDecimal("10"), isSponsored = true),
    )

    private fun provideMissingUsdQuotes() = listOf(
        null,
        emptySet(),
        setOf(QuoteStatus(rawCurrencyId = CryptoCurrency.RawID("0"))),
        setOf(usdQuote(BigDecimal.ZERO)),
    )

    data class MinAmountModel(
        val provider: SwapProvider,
        val fromAmount: BigDecimal,
        val isSponsored: Boolean,
        val fiatRateUSD: BigDecimal = BigDecimal.ONE,
    )

    private fun provideTestModels() = listOf(
        SizeLimitModel(
            userWallet = mockk<UserWallet.Cold>(relaxed = true),
            messageSize = COLD_SIZE_FITS,
            isOffered = true,
        ),
        SizeLimitModel(
            userWallet = mockk<UserWallet.Cold>(relaxed = true),
            messageSize = COLD_SIZE_FITS + 1,
            isOffered = false,
        ),
        SizeLimitModel(userWallet = mockk<UserWallet.Hot>(relaxed = true), messageSize = SIZE_FITS, isOffered = true),
        SizeLimitModel(
            userWallet = mockk<UserWallet.Hot>(relaxed = true),
            messageSize = SIZE_TOO_BIG,
            isOffered = false,
        ),
    )

    private fun provideUnsupportedProviderModels() = listOf(
        UnsupportedProviderModel(
            fromNetwork = solanaNetwork,
            isFromCoin = false,
            isToggleEnabled = true,
            solBalance = BigDecimal.ZERO,
            isLiFiKept = false,
        ),
        UnsupportedProviderModel(
            fromNetwork = solanaNetwork,
            isFromCoin = false,
            isToggleEnabled = true,
            solBalance = null,
            isLiFiKept = false,
        ),
        UnsupportedProviderModel(
            fromNetwork = solanaNetwork,
            isFromCoin = false,
            isToggleEnabled = true,
            solBalance = BigDecimal("0.01"),
            isLiFiKept = true,
        ),
        UnsupportedProviderModel(
            fromNetwork = solanaNetwork,
            isFromCoin = false,
            isToggleEnabled = false,
            solBalance = BigDecimal.ZERO,
            isLiFiKept = true,
        ),
        UnsupportedProviderModel(
            fromNetwork = solanaNetwork,
            isFromCoin = true,
            isToggleEnabled = true,
            solBalance = BigDecimal.ZERO,
            isLiFiKept = true,
        ),
        UnsupportedProviderModel(
            fromNetwork = ethNetwork,
            isFromCoin = false,
            isToggleEnabled = true,
            solBalance = BigDecimal.ZERO,
            isLiFiKept = true,
        ),
    )

    private fun provideUnsponsorableTransferModels() = listOf(
        UnsponsorableTransferModel(fromNetwork = solanaNetwork, isFromCoin = false, isToggleEnabled = false),
        UnsponsorableTransferModel(fromNetwork = solanaNetwork, isFromCoin = true),
        UnsponsorableTransferModel(fromNetwork = ethNetwork, isFromCoin = false),
    )

    private fun provideUnavailableSimulations() = listOf(
        Result.Failure(BlockchainSdkError.CustomError("node unreachable")),
        null,
    )

    /** A legacy message header with [signerCount] required signers, padded with zeros to [size] bytes. */
    private fun providerMessage(size: Int, signerCount: Int = 1): ByteArray {
        val header = byteArrayOf(signerCount.toByte(), 0, 0, signerCount.toByte()) +
            ByteArray(signerCount * PUBLIC_KEY_LENGTH) { 0x11 }
        return header + ByteArray(size - header.size)
    }

    private fun buildDexSwapData(
        message: ByteArray,
        signerCount: Int = 1,
        otherNativeFeeWei: BigDecimal? = null,
    ): SwapDataModel {
        val txData = Base64.getEncoder().encodeToString(
            byteArrayOf(signerCount.toByte()) + ByteArray(signerCount * SIGNATURE_LENGTH) + message,
        )
        return SwapDataModel(
            toTokenAmount = SwapAmount(BigDecimal("0.5"), 9),
            transaction = ExpressTransactionModel.DEX(
                fromAmount = SwapAmount(BigDecimal.ONE, 9),
                toAmount = SwapAmount(BigDecimal("0.5"), 9),
                txValue = "0",
                txId = "tx-id-123",
                txTo = "SolanaProgram",
                txExtraId = null,
                txFrom = "SolanaSender",
                txData = txData,
                otherNativeFeeWei = otherNativeFeeWei,
                gas = BigInteger.ZERO,
            ),
        )
    }

    private companion object {
        const val SIGNATURE_LENGTH = 64
        const val SIZE_FITS = 931 // exactly SolanaTransactionHelper.MAX_GASLESS_MESSAGE_SIZE — boundary case
        const val SIZE_TOO_BIG = 932
        const val PUBLIC_KEY_LENGTH = 32
        val AMOUNT_AT_MIN: BigDecimal = BigDecimal.TEN

        // The card signs up to 930 bytes and the fee payer rewrite adds a 32-byte key
        const val COLD_SIZE_FITS = 898
    }
}