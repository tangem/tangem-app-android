package com.tangem.domain.transaction.usecase.gasless

import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.demo.models.DemoConfig
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.transaction.GaslessYieldRepository
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.GaslessApproval
import com.tangem.domain.walletmanager.WalletManagersFacade
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Unit tests for [TokenFeeCalculator].
 * Tests cover fee calculation logic, error handling, and edge cases.
 */
class TokenFeeCalculatorTest {

    private lateinit var walletManagersFacade: WalletManagersFacade
    private lateinit var gaslessTransactionRepository: GaslessTransactionRepository
    private lateinit var gaslessYieldRepository: GaslessYieldRepository
    private lateinit var demoConfig: DemoConfig
    private lateinit var tokenFeeCalculator: TokenFeeCalculator

    private lateinit var mockWalletManager: EthereumWalletManager
    private lateinit var mockNetwork: Network
    private lateinit var mockUserWallet: UserWallet
    private lateinit var mockUserWalletId: UserWalletId
    private lateinit var mockTransactionData: TransactionData

    @BeforeEach
    fun setup() {
        walletManagersFacade = mockk()
        gaslessTransactionRepository = mockk()
        gaslessYieldRepository = mockk()
        demoConfig = mockk()

        tokenFeeCalculator = TokenFeeCalculator(
            walletManagersFacade = walletManagersFacade,
            gaslessTransactionRepository = gaslessTransactionRepository,
            demoConfig = demoConfig,
            gaslessYieldRepository = gaslessYieldRepository,
        )

        mockWalletManager = mockk()
        mockNetwork = mockk()
        mockUserWallet = mockk<UserWallet.Hot>()
        mockUserWalletId = mockk()
        mockTransactionData = mockk()


        // Default mock behavior
        every { demoConfig.isDemoCardId(any()) } returns false
        every { mockUserWallet.walletId } returns mockUserWalletId
    }

    // ===== calculateInitialFee Tests =====

    @Test
    fun `calculateInitialFee should return success when getFee succeeds`() = runTest {
        // Given
        val expectedFee = createMockTransactionFee()
        coEvery { mockWalletManager.getFee(mockTransactionData) } returns Result.Success(expectedFee)

        // When
        val result = tokenFeeCalculator.calculateInitialFee(
            userWallet = mockUserWallet,
            network = mockNetwork,
            walletManager = mockWalletManager,
            transactionData = mockTransactionData,
        )

        // Then
        assertTrue(result.isRight())
        result.onRight { fee ->
            assertEquals(expectedFee, fee)
        }
        coVerify { mockWalletManager.getFee(mockTransactionData) }
    }

    @Test
    fun `calculateInitialFee should return error when getFee fails`() = runTest {
        // Given
        val failure = Result.Failure(BlockchainSdkError.Ethereum.Api(1, "Failed to get fee"))
        coEvery { mockWalletManager.getFee(mockTransactionData) } returns failure

        // When
        val result = tokenFeeCalculator.calculateInitialFee(
            userWallet = mockUserWallet,
            network = mockNetwork,
            walletManager = mockWalletManager,
            transactionData = mockTransactionData,
        )

        // Then
        assertTrue(result.isLeft())
        result.onLeft { error ->
            assertTrue(error is GetFeeError.GaslessError)
        }
    }

    @Test
    fun `GIVEN allowance spender WHEN calculateInitialFee THEN estimates with simulated allowance override`() = runTest {
        // Arrange
        val expectedFee = createMockTransactionFee()
        coEvery {
            mockWalletManager.estimateFeeWithOverride(mockTransactionData, "0xSpender", isSimulate = true)
        } returns Result.Success(expectedFee)

        // Act
        val result = tokenFeeCalculator.calculateInitialFee(
            userWallet = mockUserWallet,
            network = mockNetwork,
            walletManager = mockWalletManager,
            transactionData = mockTransactionData,
            allowanceSpenderAddress = "0xSpender",
        )

        // Assert
        assertEquals(expectedFee, result.getOrNull())
        coVerify(exactly = 0) { mockWalletManager.getFee(any<TransactionData>()) }
    }

    @Test
    fun `GIVEN allowance override fails WHEN calculateInitialFee THEN returns DataError`() = runTest {
        // Arrange
        val sdkError = BlockchainSdkError.Ethereum.Api(1, "execution reverted")
        coEvery {
            mockWalletManager.estimateFeeWithOverride(mockTransactionData, "0xSpender", isSimulate = true)
        } returns Result.Failure(sdkError)

        // Act
        val result = tokenFeeCalculator.calculateInitialFee(
            userWallet = mockUserWallet,
            network = mockNetwork,
            walletManager = mockWalletManager,
            transactionData = mockTransactionData,
            allowanceSpenderAddress = "0xSpender",
        )

        // Assert
        assertEquals(GetFeeError.GaslessError.DataError(sdkError), result.leftOrNull())
    }

    @Test
    fun `GIVEN RPC rejects the allowance override WHEN calculateInitialFee THEN returns EstimateOverrideError`() =
        runTest {
            // Arrange
            val sdkError = BlockchainSdkError.Ethereum.EstimateOverrideError(
                blockchain = "ethereum",
                tokenSymbol = "USDT",
                rpcProvider = "infura",
                underlyingError = "state override not supported",
            )
            coEvery {
                mockWalletManager.estimateFeeWithOverride(mockTransactionData, "0xSpender", isSimulate = true)
            } returns Result.Failure(sdkError)

            // Act
            val result = tokenFeeCalculator.calculateInitialFee(
                userWallet = mockUserWallet,
                network = mockNetwork,
                walletManager = mockWalletManager,
                transactionData = mockTransactionData,
                allowanceSpenderAddress = "0xSpender",
            )

            // Assert
            assertEquals(
                GetFeeError.EstimateOverrideError(
                    blockchain = "ethereum",
                    tokenSymbol = "USDT",
                    rpcProvider = "infura",
                    error = "state override not supported",
                ),
                result.leftOrNull(),
            )
        }

    // ===== estimateInitialFee Tests =====

    @Test
    fun `estimateInitialFee should return success when estimation succeeds`() = runTest {
        // Given
        val amount = BigDecimal("100")
        val tokenStatus = createMockTokenStatus()
        val expectedFee = createMockTransactionFee()

        coEvery {
            walletManagersFacade.estimateFee(
                amount = any(),
                userWalletId = any(),
                network = any(),
                isYieldModuleUpgradeAllowed = false,
            )
        } returns Result.Success(expectedFee)

        // When
        val result = tokenFeeCalculator.estimateInitialFee(
            userWallet = mockUserWallet,
            amount = amount,
            txTokenCurrencyStatus = tokenStatus,
        )

        // Then
        assertTrue(result.isRight())
        result.onRight { fee ->
            assertEquals(expectedFee, fee)
        }
    }

    @Test
    fun `estimateInitialFee should return error when estimation fails`() = runTest {
        // Given
        val amount = BigDecimal("100")
        val tokenStatus = createMockTokenStatus()
        val failure = Result.Failure(BlockchainSdkError.NPError("Estimation failed"))

        coEvery {
            walletManagersFacade.estimateFee(
                amount = any(),
                userWalletId = any(),
                network = any(),
                isYieldModuleUpgradeAllowed = false,
            )
        } returns failure

        // When
        val result = tokenFeeCalculator.estimateInitialFee(
            userWallet = mockUserWallet,
            amount = amount,
            txTokenCurrencyStatus = tokenStatus,
        )

        // Then
        assertTrue(result.isLeft())
    }

    @Test
    fun `estimateInitialFee should return error when result is null`() = runTest {
        // Given
        val amount = BigDecimal("100")
        val tokenStatus = createMockTokenStatus()

        coEvery {
            walletManagersFacade.estimateFee(
                amount = any(),
                userWalletId = any(),
                network = any(),
                isYieldModuleUpgradeAllowed = false,
            )
        } returns null

        // When
        val result = tokenFeeCalculator.estimateInitialFee(
            userWallet = mockUserWallet,
            amount = amount,
            txTokenCurrencyStatus = tokenStatus,
        )

        // Then
        assertTrue(result.isLeft())
        result.onLeft { error ->
            assertTrue(error is GetFeeError.UnknownError)
        }
    }

    // ===== calculateTokenFee Tests =====

    @Test
    fun `calculateTokenFee should calculate correct fee for token payment`() = runTest {
        // Given
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("1000"),
            fiatRate = BigDecimal("1"), // 1 USDC = 1 USD
        )
        val nativeStatus = createMockNativeCurrencyStatus(
            fiatRate = BigDecimal("2000"), // 1 ETH = 2000 USD
        )
        val initialFee = createMockEIP1559Fee()

        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
        )

        // Then
        assertTrue(result.isRight())
        result.onRight { feeExtended ->
            assertNotNull(feeExtended)
            assertEquals(tokenStatus.currency.id, feeExtended.feeTokenId)
            assertTrue(feeExtended.transactionFee is TransactionFee.Single)
            // Every fee this calculator produces is relayed over EIP-712/7702, and the send step
            // dispatches on that marker alone.
            assertEquals(GaslessProtocolData.Evm, feeExtended.gaslessProtocolData)
            // main-tx per-call gas = initialFee.gasLimit * 1.40; no withdraw on the non-yield path
            assertEquals(listOf(BigInteger("140000")), feeExtended.callGasLimits)
            assertNull(feeExtended.withdrawGasLimit)
        }
    }

    @Test
    fun `GIVEN call gas limit is final WHEN calculateTokenFee THEN it is signed and priced without margin`() = runTest {
        // Arrange
        val tokenStatus = createMockTokenStatus(balance = BigDecimal("1000"), fiatRate = BigDecimal("1"))
        val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
        val initialFee = createMockEIP1559Fee() // gasLimit = 100_000

        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // Act
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
            isCallGasLimitFinal = true,
        )

        // Assert
        val feeExtended = result.getOrNull()
        val fee = feeExtended?.transactionFee?.normal as Fee.Ethereum.TokenCurrency
        // 100_000 call + 66_000 fee transfer (60_000 * 1.10) + 21_000 base gas
        assertEquals(BigInteger("187000"), fee.gasLimit)
        assertEquals(listOf(BigInteger("100000")), feeExtended.callGasLimits)
    }

    @Test
    fun `calculateTokenFee should return error when token balance is insufficient`() = runTest {
        // Given
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("0.001"), // Very small balance
            fiatRate = BigDecimal("1"),
        )
        val nativeStatus = createMockNativeCurrencyStatus(
            fiatRate = BigDecimal("2000"),
        )
        val initialFee = createMockEIP1559Fee()

        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
        )

        // Then
        assertTrue(result.isLeft())
        result.onLeft { error ->
            assertTrue(error is GetFeeError.GaslessError.NotEnoughFunds)
        }
    }

    @Test
    fun `calculateTokenFee should return error when fiatRate is null`() = runTest {
        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")
        // Given
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("1000"),
            fiatRate = null, // No fiat rate
        )
        val nativeStatus = createMockNativeCurrencyStatus(
            fiatRate = BigDecimal("2000"),
        )
        val initialFee = createMockEIP1559Fee()

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
        )

        // Then
        assertTrue(result.isLeft())
    }

    @Test
    fun `calculateTokenFee should return error when getGasLimit fails`() = runTest {
        // Given
        val tokenStatus = createMockTokenStatus()
        val nativeStatus = createMockNativeCurrencyStatus()
        val initialFee = createMockEIP1559Fee()

        val failure = Result.Failure(BlockchainSdkError.NPError("Gas limit fetch failed"))
        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns failure
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
        )

        // Then
        assertTrue(result.isLeft())
        result.onLeft { error ->
            assertTrue(error is GetFeeError.GaslessError.DataError)
        }
    }

    @Test
    fun `calculateTokenFee should handle Legacy fee type correctly`() = runTest {
        // Given
        val tokenStatus = createMockTokenStatus()
        val nativeStatus = createMockNativeCurrencyStatus()
        val initialFee = Fee.Ethereum.Legacy(
            amount = mockk(relaxed = true),
            gasLimit = BigInteger("100000"),
            gasPrice = BigInteger("50000000000"), // 50 Gwei
        )

        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
        )

        // Then
        assertTrue(result.isRight())
    }

    @Test
    fun `calculateTokenFee should reject TokenCurrency as initial fee`() = runTest {
        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // Given
        val tokenStatus = createMockTokenStatus()
        val nativeStatus = createMockNativeCurrencyStatus()
        val initialFee = Fee.Ethereum.TokenCurrency(
            amount = mockk(relaxed = true),
            gasLimit = BigInteger("100000"),
            coinPriceInToken = BigInteger("1000"),
            feeTransferGasLimit = BigInteger("60000"),
            baseGas = BigInteger("21000"),
        )

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
        )

        // Then
        assertTrue(result.isLeft())
    }

    @Test
    fun `calculateTokenFee should apply 1 percent increase to token price`() = runTest {
        // Expected

        val expectedAmount = Amount(
            value = BigDecimal("34.050000000000000000000000000000000000"),
            token = Token(
                name = "USDC",
                symbol = "USDC",
                contractAddress = "0xUSDC",
                decimals = 6,
            )
        )
        // 100_000 * 1.40 + 66_000 + 21_000
        val expectedGasLimit = "227000".toBigInteger()
        val expectedCoinPriceInToken = BigInteger("2020000000") // 2000 * 1.01 * 10^6
        val expectedFeeTransferLimit = "66000".toBigInteger()
        val expectedBaseGas = "21000".toBigInteger()

        // Given
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("1000"),
            fiatRate = BigDecimal("1"),
            decimals = 6,
        )
        val nativeStatus = createMockNativeCurrencyStatus(
            fiatRate = BigDecimal("2000"),
            decimals = 18,
        )
        val initialFee = createMockEIP1559Fee()

        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
        )

        // Then
        assertTrue(result.isRight())
        result.onRight { feeExtended ->
            val fee = feeExtended.transactionFee.normal as Fee.Ethereum.TokenCurrency

            assertEquals(expectedAmount, fee.amount)
            assertEquals(expectedGasLimit, fee.gasLimit)
            assertEquals(expectedCoinPriceInToken, fee.coinPriceInToken)
            assertEquals(expectedFeeTransferLimit, fee.feeTransferGasLimit)
            assertEquals(expectedBaseGas, fee.baseGas)
        }
    }

    // ===== Yield-path Tests =====

    /**
     * With active yield, a token whose plain balance is small (not enough to pay the fee on its own) must NOT
     * raise NotEnoughFunds — the resolver decides coverage. The gas limit must include the extra withdraw gas.
     *
     * Here `userWallet` is not passed (null), so the withdraw gas estimation is skipped and the
     * deterministic fallback [WITHDRAW_GAS_LIMIT] is used.
     *
     * Expected gasLimit breakdown (matching companion constants):
     *   initialFee.gasLimit  = 100_000 * 1.40 = 140_000
     *   feeTransferGasLimit  = 60_000 * 1.10 = 66_000
     *   baseGas              = 21_000
     *   WITHDRAW_GAS_LIMIT   = 150_000 * 1.40 = 210_000
     *   total                = 437_000
     */
    @Test
    fun `calculateTokenFee with active yield but no wallet falls back to WITHDRAW_GAS_LIMIT`() = runTest {
        // Given
        val activeYieldStatus = YieldSupplyStatus(
            isActive = true,
            isInitialized = true,
            isAllowedToSpend = true,
            effectiveProtocolBalance = BigDecimal("100"), // yield covers the rest
        )
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("0.001"), // tiny plain balance — insufficient on its own
            fiatRate = BigDecimal("1"),
        ).withYieldSupplyStatus(activeYieldStatus)

        val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
        val initialFee = createMockEIP1559Fee() // gasLimit = 100_000

        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
            isYieldActive = true,
        )

        // Then
        assertTrue(result.isRight(), "Expected success on yield path with small plain balance")
        result.onRight { feeExtended ->
            val fee = feeExtended.transactionFee.normal as Fee.Ethereum.TokenCurrency
            // gasLimit = 140_000 + 66_000 + 21_000 + 210_000 = 437_000
            assertEquals(BigInteger("437000"), fee.gasLimit, "gasLimit must include WITHDRAW_GAS_LIMIT (150000)")
            // feeTransferGasLimit stored in the fee object = 66_000
            assertEquals(BigInteger("66000"), fee.feeTransferGasLimit, "feeTransferGasLimit = 60000 * 1.10")
            // v2 per-call gas limits, both padded by 40%: main = 100_000 * 1.40, withdraw = 150_000 * 1.40
            assertEquals(listOf(BigInteger("140000")), feeExtended.callGasLimits)
            assertEquals(BigInteger("210000"), feeExtended.withdrawGasLimit)
        }
    }

    /**
     * With active yield, when getGasLimit reverts due to zero plain balance
     * (BlockchainSdkError.Ethereum.ExecutionReverted wrapped in WrappedThrowable),
     * calculateTokenFee must use the deterministic FALLBACK_FEE_TRANSFER_GAS_LIMIT (100_000) instead of raising.
     *
     * Expected breakdown:
     *   initialFee.gasLimit     = 100_000 * 1.40 = 140_000
     *   feeTransferGasLimit     = 100_000 * 1.10 = 110_000   (FALLBACK_FEE_TRANSFER_GAS_LIMIT * 1.10)
     *   baseGas                 = 21_000
     *   WITHDRAW_GAS_LIMIT      = 150_000 * 1.40 = 210_000
     *   total gasLimit          = 481_000
     */
    @Test
    fun `calculateTokenFee with active yield uses fallback gas when transfer estimation reverts with insufficient funds`() =
        runTest {
            // Given
            val activeYieldStatus = YieldSupplyStatus(
                isActive = true,
                isInitialized = true,
                isAllowedToSpend = true,
                effectiveProtocolBalance = BigDecimal("100"),
            )
            // Zero plain balance — exactly the condition that causes estimation revert
            val tokenStatus = createMockTokenStatus(
                balance = BigDecimal("0"),
                fiatRate = BigDecimal("1"),
            ).withYieldSupplyStatus(activeYieldStatus)

            val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
            val initialFee = createMockEIP1559Fee() // gasLimit = 100_000

            val revertException = BlockchainSdkError.Ethereum.ExecutionReverted(code = 3, message = "execution reverted")
            val wrappedError = BlockchainSdkError.WrappedThrowable(revertException)
            coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Failure(wrappedError)
            coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
            every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

            // When
            val result = tokenFeeCalculator.calculateTokenFee(
                walletManager = mockWalletManager,
                tokenForPayFeeStatus = tokenStatus,
                nativeCurrencyStatus = nativeStatus,
                initialFee = initialFee,
                isYieldActive = true,
            )

            // Then
            assertTrue(result.isRight(), "Expected success with fallback gas on yield path")
            result.onRight { feeExtended ->
                val fee = feeExtended.transactionFee.normal as Fee.Ethereum.TokenCurrency
                // feeTransferGasLimit = FALLBACK_FEE_TRANSFER_GAS_LIMIT (100_000) * 1.10 = 110_000
                assertEquals(
                    BigInteger("110000"),
                    fee.feeTransferGasLimit,
                    "feeTransferGasLimit must use fallback (100000 * 1.10 = 110000)",
                )
                // gasLimit = 140_000 + 110_000 + 21_000 + 210_000 = 481_000
                assertEquals(
                    BigInteger("481000"),
                    fee.gasLimit,
                    "gasLimit must include WITHDRAW_GAS_LIMIT (150000)",
                )
            }
        }

    /**
     * Same as above, but for tokens that revert without a reason string: USDT aborts with an `INVALID` opcode
     * and arrives as a plain `BlockchainSdkError.Ethereum.Api`, which must read as "no liquid balance" too.
     */
    @Test
    fun `calculateTokenFee with active yield uses fallback gas when transfer estimation reverts with invalid opcode`() =
        runTest {
            // Given
            val activeYieldStatus = YieldSupplyStatus(
                isActive = true,
                isInitialized = true,
                isAllowedToSpend = true,
                effectiveProtocolBalance = BigDecimal("100"),
            )
            val tokenStatus = createMockTokenStatus(
                balance = BigDecimal("0"),
                fiatRate = BigDecimal("1"),
            ).withYieldSupplyStatus(activeYieldStatus)

            val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
            val initialFee = createMockEIP1559Fee() // gasLimit = 100_000

            // Simulate USDT reverting the probe transfer: -32000 "invalid opcode: INVALID"
            val invalidOpcodeError = BlockchainSdkError.Ethereum.Api(-32000, "invalid opcode: INVALID")
            val wrappedError = BlockchainSdkError.WrappedThrowable(invalidOpcodeError)
            coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Failure(wrappedError)
            coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
            every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

            // When
            val result = tokenFeeCalculator.calculateTokenFee(
                walletManager = mockWalletManager,
                tokenForPayFeeStatus = tokenStatus,
                nativeCurrencyStatus = nativeStatus,
                initialFee = initialFee,
                isYieldActive = true,
            )

            // Then
            assertTrue(result.isRight(), "Expected success with fallback gas on yield path")
            result.onRight { feeExtended ->
                val fee = feeExtended.transactionFee.normal as Fee.Ethereum.TokenCurrency
                assertEquals(
                    BigInteger("110000"),
                    fee.feeTransferGasLimit,
                    "feeTransferGasLimit must use fallback (100000 * 1.10 = 110000)",
                )
                // gasLimit = 140_000 + 110_000 + 21_000 + 210_000 = 481_000
                assertEquals(BigInteger("481000"), fee.gasLimit)
            }
        }

    /**
     * A transport failure is not a revert: with no answer from the node the liquid balance is unknown, so
     * the calculator must not assume "no funds".
     */
    @Test
    fun `calculateTokenFee with active yield raises DataError when transfer estimation fails on transport`() = runTest {
        // Given
        val activeYieldStatus = YieldSupplyStatus(
            isActive = true,
            isInitialized = true,
            isAllowedToSpend = true,
            effectiveProtocolBalance = BigDecimal("100"),
        )
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("0"),
            fiatRate = BigDecimal("1"),
        ).withYieldSupplyStatus(activeYieldStatus)

        val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
        val initialFee = createMockEIP1559Fee()

        val transportError = BlockchainSdkError.WrappedThrowable(IOException("timeout"))
        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Failure(transportError)
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
            isYieldActive = true,
        )

        // Then
        assertTrue(result.isLeft(), "A transport failure must not be swallowed as a missing balance")
        result.onLeft { error ->
            assertTrue(error is GetFeeError.GaslessError.DataError)
        }
    }

    /**
     * Non-yield counterpart of the invalid-opcode case: a dust balance must surface as NotEnoughFunds,
     * not as an opaque DataError.
     */
    @Test
    fun `calculateTokenFee without yield raises NotEnoughFunds when transfer estimation reverts with invalid opcode`() =
        runTest {
            // Given
            val tokenStatus = createMockTokenStatus(
                balance = BigDecimal("0.001"), // dust — non-zero, so the early exit does not trigger
                fiatRate = BigDecimal("1"),
            )
            val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
            val initialFee = createMockEIP1559Fee()

            val invalidOpcodeError = BlockchainSdkError.Ethereum.Api(-32000, "invalid opcode: INVALID")
            val wrappedError = BlockchainSdkError.WrappedThrowable(invalidOpcodeError)
            coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Failure(wrappedError)
            coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
            every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

            // When — default isYieldActive = false
            val result = tokenFeeCalculator.calculateTokenFee(
                walletManager = mockWalletManager,
                tokenForPayFeeStatus = tokenStatus,
                nativeCurrencyStatus = nativeStatus,
                initialFee = initialFee,
            )

            // Then
            assertTrue(result.isLeft())
            result.onLeft { error ->
                assertTrue(error is GetFeeError.GaslessError.NotEnoughFunds)
            }
        }

    /**
     * Confirms that the non-yield path (isYieldActive = false, default) is unchanged:
     * a token with insufficient plain balance still raises NotEnoughFunds.
     */
    @Test
    fun `calculateTokenFee without yield still raises NotEnoughFunds on insufficient balance`() = runTest {
        // Given
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("0.001"), // very small — insufficient
            fiatRate = BigDecimal("1"),
        )
        val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
        val initialFee = createMockEIP1559Fee()

        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")

        // When — default isYieldActive = false
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
        )

        // Then
        assertTrue(result.isLeft(), "Non-yield path must still raise NotEnoughFunds for insufficient balance")
        result.onLeft { error ->
            assertTrue(error is GetFeeError.GaslessError.NotEnoughFunds)
        }
    }

    /**
     * With active yield AND a wallet, the withdraw gas limit is estimated on-chain via a probe
     * `withdraw(yieldToken, 10000)` against the yield module. The estimated value (here 200_000) flows into
     * BOTH the maxTokenFee cap and the signed per-call withdraw gas limit — not the hardcoded fallback.
     *
     * Expected gasLimit breakdown:
     *   initialFee.gasLimit  = 100_000 * 1.40 = 140_000
     *   feeTransferGasLimit  = 60_000 * 1.10 = 66_000
     *   baseGas              = 21_000
     *   estimated withdraw   = 200_000 * 1.40 = 280_000
     *   total                = 507_000
     */
    @Test
    fun `calculateTokenFee with active yield and wallet estimates withdraw gas on-chain`() = runTest {
        // Given
        val activeYieldStatus = YieldSupplyStatus(
            isActive = true,
            isInitialized = true,
            isAllowedToSpend = true,
            effectiveProtocolBalance = BigDecimal("100"),
        )
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("0.001"),
            fiatRate = BigDecimal("1"),
        ).withYieldSupplyStatus(activeYieldStatus)

        val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
        val initialFee = createMockEIP1559Fee() // gasLimit = 100_000

        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")
        // fee-transfer estimation (to the fee receiver) vs. withdraw estimation (to the yield module)
        coEvery {
            mockWalletManager.getGasLimit(any(), "0xFeeReceiver", any())
        } returns Result.Success(BigInteger("60000"))
        coEvery {
            mockWalletManager.getGasLimit(any(), "0xModule", any())
        } returns Result.Success(BigInteger("200000"))
        coEvery {
            gaslessYieldRepository.getYieldContractAddress(mockUserWalletId, any())
        } returns "0xModule"
        coEvery {
            gaslessYieldRepository.createPartialWithdrawCallData(mockUserWalletId, any(), any())
        } returns mockk<SmartContractCallData>(relaxed = true)

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
            isYieldActive = true,
            userWallet = mockUserWallet,
        )

        // Then
        assertTrue(result.isRight(), "Expected success on yield path with on-chain withdraw estimation")
        result.onRight { feeExtended ->
            val fee = feeExtended.transactionFee.normal as Fee.Ethereum.TokenCurrency
            // gasLimit = 140_000 + 66_000 + 21_000 + 280_000 = 507_000
            assertEquals(BigInteger("507000"), fee.gasLimit, "gasLimit must include the estimated withdraw gas")
            // v2 per-call gas limits, both padded by 40%: main = 100_000 * 1.40, withdraw = 200_000 * 1.40
            assertEquals(listOf(BigInteger("140000")), feeExtended.callGasLimits)
            assertEquals(BigInteger("280000"), feeExtended.withdrawGasLimit)
        }
        coVerify { gaslessYieldRepository.getYieldContractAddress(mockUserWalletId, any()) }
        coVerify { mockWalletManager.getGasLimit(any(), "0xModule", any()) }
    }

    /**
     * When the yield module address is unavailable (e.g. module not yet deployed), the on-chain estimation
     * is skipped and the calculator falls back to [WITHDRAW_GAS_LIMIT] — even though a wallet is provided.
     */
    @Test
    fun `calculateTokenFee with active yield falls back when yield module address is unavailable`() = runTest {
        // Given
        val activeYieldStatus = YieldSupplyStatus(
            isActive = true,
            isInitialized = true,
            isAllowedToSpend = true,
            effectiveProtocolBalance = BigDecimal("100"),
        )
        val tokenStatus = createMockTokenStatus(
            balance = BigDecimal("0.001"),
            fiatRate = BigDecimal("1"),
        ).withYieldSupplyStatus(activeYieldStatus)

        val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
        val initialFee = createMockEIP1559Fee()

        coEvery { mockWalletManager.getGasLimit(any(), any(), any()) } returns Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")
        coEvery { gaslessYieldRepository.getYieldContractAddress(mockUserWalletId, any()) } returns null

        // When
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = initialFee,
            isYieldActive = true,
            userWallet = mockUserWallet,
        )

        // Then
        assertTrue(result.isRight())
        result.onRight { feeExtended ->
            // gasLimit = 140_000 + 66_000 + 21_000 + 210_000 (fallback * 1.40) = 437_000
            val fee = feeExtended.transactionFee.normal as Fee.Ethereum.TokenCurrency
            assertEquals(BigInteger("437000"), fee.gasLimit)
            assertEquals(BigInteger("210000"), feeExtended.withdrawGasLimit)
        }
        // withdraw estimation must NOT be attempted without a module address
        coVerify(exactly = 0) { gaslessYieldRepository.createPartialWithdrawCallData(any(), any(), any()) }
    }

    // ===== calculateTokenFee with integrated approve =====

    @Test
    fun `GIVEN approval WHEN calculateTokenFee THEN adds padded approve gas and exposes its limit`() = runTest {
        // Arrange
        val tokenStatus = createMockTokenStatus(balance = BigDecimal("1000"), fiatRate = BigDecimal("1"))
        val nativeStatus = createMockNativeCurrencyStatus(fiatRate = BigDecimal("2000"))
        val approval = createApproval()
        stubFeeTransfer()
        coEvery { mockWalletManager.getGasLimit(any(), APPROVE_TOKEN_CONTRACT, any()) } returns
            Result.Success(BigInteger("46000"))

        // Act
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = tokenStatus,
            nativeCurrencyStatus = nativeStatus,
            initialFee = createMockEIP1559Fee(),
            approval = approval,
        )

        // Assert
        val feeExtended = result.getOrNull()!!
        val fee = feeExtended.transactionFee.normal as Fee.Ethereum.TokenCurrency
        // 140_000 main + 66_000 fee transfer + 21_000 base + 64_400 approve (46_000 * 1.40)
        assertEquals(BigInteger("291400"), fee.gasLimit)
        assertEquals(BigInteger("64400"), feeExtended.approveGasLimit)
    }

    @Test
    fun `GIVEN no approval WHEN calculateTokenFee THEN leaves approve gas limit unset`() = runTest {
        // Arrange
        stubFeeTransfer()

        // Act
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = createMockTokenStatus(),
            nativeCurrencyStatus = createMockNativeCurrencyStatus(),
            initialFee = createMockEIP1559Fee(),
        )

        // Assert
        assertNull(result.getOrNull()!!.approveGasLimit)
    }

    @Test
    fun `GIVEN approve gas estimation fails WHEN calculateTokenFee THEN returns DataError`() = runTest {
        // Arrange
        val sdkError = BlockchainSdkError.NPError("approve estimation failed")
        stubFeeTransfer()
        coEvery { mockWalletManager.getGasLimit(any(), APPROVE_TOKEN_CONTRACT, any()) } returns
            Result.Failure(sdkError)

        // Act
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = createMockTokenStatus(),
            nativeCurrencyStatus = createMockNativeCurrencyStatus(),
            initialFee = createMockEIP1559Fee(),
            approval = createApproval(),
        )

        // Assert
        assertEquals(GetFeeError.GaslessError.DataError(sdkError), result.leftOrNull())
    }

    @Test
    fun `GIVEN approval without call data WHEN calculateTokenFee THEN returns error`() = runTest {
        // Arrange
        stubFeeTransfer()

        // Act
        val result = tokenFeeCalculator.calculateTokenFee(
            walletManager = mockWalletManager,
            tokenForPayFeeStatus = createMockTokenStatus(),
            nativeCurrencyStatus = createMockNativeCurrencyStatus(),
            initialFee = createMockEIP1559Fee(),
            approval = createApproval(extras = null),
        )

        // Assert
        assertTrue(result.isLeft())
        coVerify(exactly = 0) { mockWalletManager.getGasLimit(any(), APPROVE_TOKEN_CONTRACT, any()) }
    }

    // ===== Helper Methods =====

    private fun stubFeeTransfer() {
        coEvery { mockWalletManager.getGasLimit(any(), "0xFeeReceiver", any()) } returns
            Result.Success(BigInteger("60000"))
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns "0xFeeReceiver"
        every { gaslessTransactionRepository.getBaseGasForTransaction() } returns BigInteger("21000")
    }

    private fun createApproval(
        extras: EthereumTransactionExtras? = EthereumTransactionExtras(
            callData = object : SmartContractCallData {
                override val methodId = "0x095ea7b3"
                override val data = byteArrayOf(0x09, 0x5e)
                override fun validate(blockchain: com.tangem.blockchain.common.Blockchain) = true
            },
        ),
    ) = GaslessApproval(
        spenderAddress = "0xSpender",
        approvalTransaction = TransactionData.Uncompiled(
            amount = mockk(relaxed = true),
            fee = null,
            sourceAddress = "0xSource",
            destinationAddress = APPROVE_TOKEN_CONTRACT,
            extras = extras,
        ),
    )

    private fun createMockTransactionFee(): TransactionFee {
        val fee = Fee.Ethereum.EIP1559(
            amount = mockk(relaxed = true),
            gasLimit = BigInteger("100000"),
            maxFeePerGas = BigInteger("50000000000"),
            priorityFee = BigInteger("1000000000"),
        )
        return TransactionFee.Single(normal = fee)
    }

    private fun createMockEIP1559Fee(): Fee.Ethereum.EIP1559 {
        return Fee.Ethereum.EIP1559(
            amount = mockk(relaxed = true),
            gasLimit = BigInteger("100000"),
            maxFeePerGas = BigInteger("50000000000"), // 50 Gwei
            priorityFee = BigInteger("1000000000"), // 1 Gwei
        )
    }

    private fun createMockTokenStatus(
        balance: BigDecimal = BigDecimal("1000"),
        fiatRate: BigDecimal? = BigDecimal("1"),
        decimals: Int = 6,
    ): CryptoCurrencyStatus {
        val token = mockk<CryptoCurrency.Token>(relaxed = true)
        every { token.symbol } returns "USDC"
        every { token.contractAddress } returns "0xUSDC"
        every { token.decimals } returns decimals
        every { token.network } returns mockNetwork
        every { token.id } returns mockk(relaxed = true)

        val status = mockk<CryptoCurrencyStatus>()
        every { status.currency } returns token
        every { status.value.amount } returns balance
        every { status.value.fiatRate } returns fiatRate
        every { status.value.contributions } returns emptyList()

        return status
    }

    /**
     * Returns a copy of this [CryptoCurrencyStatus] mock with [yieldSupplyStatus] overridden.
     * Since [CryptoCurrencyStatus] is a mockk, we create a new mock that delegates everything and
     * overrides only [yieldSupplyStatus].
     */
    private fun CryptoCurrencyStatus.withYieldSupplyStatus(yieldSupplyStatus: YieldSupplyStatus?): CryptoCurrencyStatus {
        val original = this
        val newStatus = mockk<CryptoCurrencyStatus>()
        every { newStatus.currency } returns original.currency
        every { newStatus.value.amount } returns original.value.amount
        every { newStatus.value.fiatRate } returns original.value.fiatRate
        every { newStatus.value.contributions } returns listOfNotNull(
            yieldSupplyStatus?.let { YieldSupplyContribution(status = it, source = StatusSource.ACTUAL) },
        )
        return newStatus
    }

    private fun createMockNativeCurrencyStatus(
        fiatRate: BigDecimal? = BigDecimal("2000"),
        decimals: Int = 18,
    ): CryptoCurrencyStatus {
        val coin = mockk<CryptoCurrency.Coin>(relaxed = true)
        every { coin.symbol } returns "ETH"
        every { coin.decimals } returns decimals
        every { coin.network } returns mockNetwork

        val status = mockk<CryptoCurrencyStatus>()
        every { status.currency } returns coin
        every { status.value.fiatRate } returns fiatRate
        every { status.value.contributions } returns emptyList()

        return status
    }

    private companion object {
        const val APPROVE_TOKEN_CONTRACT = "0xApproveToken"
    }
}