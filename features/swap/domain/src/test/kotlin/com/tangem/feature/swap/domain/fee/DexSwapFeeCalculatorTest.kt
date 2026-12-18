package com.tangem.feature.swap.domain.fee

import android.util.Base64
import com.tangem.domain.utils.convertToSdkAmount
import com.tangem.common.extensions.hexToBytes
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplySwapCallData
import com.tangem.blockchain.yieldsupply.providers.YieldModuleVersionIndeterminateException
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.solana.SolanaTransactionHelper
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.AmountType
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.TransactionExtras
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.yieldsupply.providers.YieldModuleUpgradeUnavailableException
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.common.ui.bottomsheet.permission.state.ApproveType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.GaslessApproval
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.usecase.CreateApprovalTransactionUseCase
import com.tangem.domain.transaction.usecase.CreateTransactionDataExtrasUseCase
import com.tangem.domain.transaction.usecase.CreateTransferTransactionUseCase
import com.tangem.domain.transaction.usecase.GetEthSpecificFeeUseCase
import com.tangem.domain.transaction.usecase.GetFeeUseCase
import com.tangem.domain.transaction.usecase.gasless.GetFeeForGaslessUseCase
import com.tangem.domain.transaction.usecase.gasless.GetFeeForTokenUseCase
import com.tangem.domain.transaction.usecase.gasless.GetTronGaslessFeeUseCase
import com.tangem.domain.transaction.usecase.gasless.IsTronGaslessSupportedUseCase
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.tron.TronGaslessSwap
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.yield.supply.usecase.WrapYieldSwapCallDataWithUpgradeUseCase
import com.tangem.feature.swap.domain.buildSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.tron.TronTransferFixtures
import com.tangem.features.swap.SwapFeatureToggles
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.test.core.ProvideTestModels
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.jupiter.api.Nested

/**
 * Unit tests for [DexSwapFeeCalculator] ([REDACTED_TASK_KEY] — Phase 2).
 *
 * Mirrors the cases from `SwapInteractorImplLoadFeeForDexTest` and
 * `SwapInteractorImplOtherNativeFeeTest` but exercises the calculator directly with a
 * minimal set of mocks instead of going through the public `findBestQuote` entry point.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DexSwapFeeCalculatorTest {

    private val ethNetwork = Blockchain.Ethereum.toNetworkId()
    private val solanaNetwork = Blockchain.Solana.toNetworkId()
    private val bitcoinNetwork = Blockchain.Bitcoin.toNetworkId()
    private val tronNetwork = Blockchain.Tron.toNetworkId()

    private val getFeeUseCase: GetFeeUseCase = mockk(relaxed = true)
    private val getEthSpecificFeeUseCase: GetEthSpecificFeeUseCase = mockk(relaxed = true)
    private val getFeeForTokenUseCase: GetFeeForTokenUseCase = mockk(relaxed = true)
    private val createTransactionExtrasUseCase: CreateTransactionDataExtrasUseCase = mockk(relaxed = true)
    private val walletManagersFacade: WalletManagersFacade = mockk(relaxed = true)
    private val wrapYieldSwapCallDataWithUpgradeUseCase: WrapYieldSwapCallDataWithUpgradeUseCase = mockk(relaxed = true)
    private val getTronGaslessFeeUseCase: GetTronGaslessFeeUseCase = mockk()
    private val isTronGaslessSupportedUseCase: IsTronGaslessSupportedUseCase = mockk()
    private val getFeeForGaslessUseCase: GetFeeForGaslessUseCase = mockk(relaxed = true)
    private val createApprovalTransactionUseCase: CreateApprovalTransactionUseCase = mockk(relaxed = true)
    private val createTransferTransactionUseCase: CreateTransferTransactionUseCase = mockk()
    private val swapFeatureToggles: SwapFeatureToggles = mockk()

    private val dexBump = PatchEthGasLimitForSwap(percentage = PatchEthGasLimitForSwap.DEX_PERCENTAGE)
    private val yieldBump = PatchEthGasLimitForSwap(percentage = 140)

    private val sut: DexSwapFeeCalculator by lazy {
        DexSwapFeeCalculator(
            getFeeUseCase = getFeeUseCase,
            getEthSpecificFeeUseCase = getEthSpecificFeeUseCase,
            getFeeForTokenUseCase = getFeeForTokenUseCase,
            createTransactionExtrasUseCase = createTransactionExtrasUseCase,
            walletManagersFacade = walletManagersFacade,
            patchEthGasLimitForSwap = dexBump,
            patchEthGasLimitForYieldSwap = yieldBump,
            wrapYieldSwapCallDataWithUpgradeUseCase = wrapYieldSwapCallDataWithUpgradeUseCase,
            getTronGaslessFeeUseCase = getTronGaslessFeeUseCase,
            isTronGaslessSupportedUseCase = isTronGaslessSupportedUseCase,
            getFeeForGaslessUseCase = getFeeForGaslessUseCase,
            createApprovalTransactionUseCase = createApprovalTransactionUseCase,
            createTransferTransactionUseCase = createTransferTransactionUseCase,
            swapFeatureToggles = swapFeatureToggles,
        )
    }

    @BeforeEach
    fun setup() {
        // Default: native balance is plenty.
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("10")
        every { createTransactionExtrasUseCase.invoke(data = any(), network = any()) } returns
            mockk<TransactionExtras>(relaxed = true).right()
        every { swapFeatureToggles.isTronGaslessTransferEnabled } returns true
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        unmockkAll()
    }

    // -------------------------------------------------------------------------
    // EVM happy path
    // -------------------------------------------------------------------------

    @Test
    fun `EVM DEX swap propagates extras destinationAddress sourceAddress and amount to getFeeUseCase`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val transaction = buildDex(
            txValue = "1000000000000000", // 0.001 ETH
            txTo = "0xRecipient",
            txFrom = "0xSender",
            txData = "0xPayload",
        )
        val capturedTxData = slot<TransactionData>()
        coEvery {
            getFeeUseCase.invoke(
                userWallet = any(),
                network = any(),
                transactionData = capture(capturedTxData),
            )
        } returns mockk<TransactionFee.Single>(relaxed = true).right()

        sut.calculate(fromStatus, transaction)

        assertThat(capturedTxData.isCaptured).isTrue()
        val uncompiled = capturedTxData.captured as TransactionData.Uncompiled
        assertThat(uncompiled.destinationAddress).isEqualTo("0xRecipient")
        assertThat(uncompiled.sourceAddress).isEqualTo("0xSender")
        // amount.value is the txValue moved-point-left by native decimals (18 for ETH) → 0.001
        assertThat(uncompiled.amount.value).isEquivalentAccordingToCompareTo(BigDecimal("0.001"))
        // extras came from createTransactionExtrasUseCase
        assertThat(uncompiled.extras).isNotNull()
    }

    // -------------------------------------------------------------------------
    // EVM zero-balance no longer short-circuits (guard removed)
    //
    // Previously a zero native balance raised UnknownError *before* any fee call. That guard was
    // removed, so a zero-balance quote must still surface a fee: when the tx amount fits the (zero)
    // balance the normal getFeeUseCase path runs; when it does not, the balance check throws and the
    // calculator falls back to getEthSpecificFeeUseCase via the IllegalStateException branch.
    // -------------------------------------------------------------------------

    @Test
    fun `EVM DEX swap with native balance ZERO no longer short-circuits and computes fee via getFeeUseCase`() =
        runTest {
            val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
            // txValue "0" → amountToSend 0, so `nativeBalance(0) < 0` is false and the main path runs.
            val transaction = buildDex(txValue = "0")
            coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal.ZERO
            coEvery {
                getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
            } returns TransactionFee.Single(normal = ethLegacyFee()).right()

            val result = sut.calculate(fromStatus, transaction)

            // The removed guard means the fee is now computed instead of raising UnknownError.
            assertThat(result.isRight()).isTrue()
            coVerify(exactly = 1) {
                getFeeUseCase.invoke(
                    userWallet = any(),
                    network = any(),
                    transactionData = any<TransactionData>(),
                )
            }
            coVerify(exactly = 0) {
                getEthSpecificFeeUseCase.invoke(
                    userWallet = any(),
                    cryptoCurrency = any(),
                    gasLimit = any(),
                    gasPrice = any(),
                )
            }
        }

    @Test
    fun `EVM DEX swap with native balance ZERO falls back to getEthSpecificFeeUseCase when txValue exceeds balance`() =
        runTest {
            val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
            val gas = BigInteger.valueOf(120_000L)
            // txValue 0.001 ETH > zero balance → `nativeBalance < amountToSend` throws → gas fallback.
            val transaction = buildDex(txValue = "1000000000000000", gas = gas)
            coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal.ZERO
            coEvery {
                getEthSpecificFeeUseCase.invoke(
                    userWallet = any(),
                    cryptoCurrency = any(),
                    gasLimit = any(),
                    gasPrice = any(),
                )
            } returns TransactionFee.Choosable(
                minimum = ethLegacyFee(),
                normal = ethLegacyFee(),
                priority = ethLegacyFee(),
            ).right()

            val result = sut.calculate(fromStatus, transaction)

            // Zero balance now falls back instead of raising UnknownError up-front.
            assertThat(result.isRight()).isTrue()
            coVerify(exactly = 1) {
                getEthSpecificFeeUseCase.invoke(
                    userWallet = any(),
                    cryptoCurrency = any(),
                    gasLimit = gas,
                    gasPrice = any(),
                )
            }
            // The balance check throws before the main fee call, so getFeeUseCase is never reached.
            coVerify(exactly = 0) {
                getFeeUseCase.invoke(
                    userWallet = any(),
                    network = any(),
                    transactionData = any<TransactionData>(),
                )
            }
        }

    // -------------------------------------------------------------------------
    // EVM IllegalStateException → fallback to GetEthSpecificFeeUseCase
    // -------------------------------------------------------------------------

    @Test
    fun `EVM DEX swap falls back to getEthSpecificFeeUseCase when txValue is null`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val gas = BigInteger.valueOf(150_000L)
        val transaction = buildDex(txValue = null, gas = gas)

        coEvery {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        } returns mockk<TransactionFee.Choosable>(relaxed = true).right()

        sut.calculate(fromStatus, transaction)

        coVerify(exactly = 1) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = gas,
                gasPrice = any(),
            )
        }
    }

    @Test
    fun `EVM DEX swap falls back to getEthSpecificFeeUseCase when createTransactionExtrasUseCase fails`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val gas = BigInteger.valueOf(75_000L)
        val transaction = buildDex(txValue = "1000000000000000", gas = gas)

        every {
            createTransactionExtrasUseCase.invoke(data = any(), network = any())
        } returns IllegalStateException("forced fail").left()

        coEvery {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        } returns mockk<TransactionFee.Choosable>(relaxed = true).right()

        sut.calculate(fromStatus, transaction)

        coVerify(exactly = 1) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = gas,
                gasPrice = any(),
            )
        }
    }

    @Test
    fun `EVM DEX swap falls back to getEthSpecificFeeUseCase when getFeeUseCase returns Left`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val gas = BigInteger.valueOf(50_000L)
        val transaction = buildDex(txValue = "1000000000000000", gas = gas)

        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns GetFeeError.UnknownError.left()

        coEvery {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        } returns mockk<TransactionFee.Choosable>(relaxed = true).right()

        sut.calculate(fromStatus, transaction)

        coVerify(exactly = 1) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = gas,
                gasPrice = any(),
            )
        }
    }

    @Test
    fun `EVM DEX swap raises UnknownError when getFeeUseCase fails and transaction gas is null`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val transaction = buildDex(txValue = "1000000000000000", gas = null)

        // Force ISE in the main path so we enter the gas-fallback branch.
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns GetFeeError.UnknownError.left()

        val result = sut.calculate(fromStatus, transaction)

        assertThat(result.isLeft()).isTrue()
        result.onLeft { error ->
            assertThat(error).isEqualTo(GetFeeError.UnknownError)
        }
        // Fallback use-case must NOT be invoked when gas is null — there's nothing to feed it.
        coVerify(exactly = 0) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        }
    }

    @ParameterizedTest
    @MethodSource("provideEstimationErrorModels")
    fun `GIVEN estimation fails WHEN calculate THEN fallback only for errors other than revert`(
        model: EstimationErrorModel,
    ) = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val transaction = buildDex(txValue = "1000000000000000", gas = BigInteger.valueOf(8_000_000L))
        val sdkError = if (model.isWrapped) BlockchainSdkError.WrappedThrowable(model.sdkError) else model.sdkError
        val estimationError = GetFeeError.DataError(sdkError)
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns estimationError.left()
        coEvery {
            getEthSpecificFeeUseCase.invoke(userWallet = any(), cryptoCurrency = any(), gasLimit = any(), gasPrice = any())
        } returns mockk<TransactionFee.Choosable>(relaxed = true).right()

        // Act
        val result = sut.calculate(fromStatus, transaction)

        // Assert
        if (model.isFallbackExpected) {
            assertThat(result.getOrNull()?.transactionFee).isInstanceOf(TransactionFeeResult.Loaded::class.java)
        } else {
            assertThat(result.leftOrNull()).isEqualTo(estimationError)
        }
        coVerify(exactly = if (model.isFallbackExpected) 1 else 0) {
            getEthSpecificFeeUseCase.invoke(userWallet = any(), cryptoCurrency = any(), gasLimit = any(), gasPrice = any())
        }
    }

    @Test
    fun `EVM DEX swap falls back to getEthSpecificFeeUseCase when getFeeForTokenUseCase returns Left`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val selectedToken = buildSwapCurrencyStatus(
            networkRawId = ethNetwork,
            contractAddress = "0xToken",
            isCoin = false,
        ).status
        val gas = BigInteger.valueOf(99_000L)
        val transaction = buildDex(txValue = "1000000000000000", gas = gas)

        coEvery {
            getFeeForTokenUseCase.invoke(userWallet = any(), token = any(), transactionData = any())
        } returns GetFeeError.UnknownError.left()

        coEvery {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        } returns mockk<TransactionFee.Choosable>(relaxed = true).right()

        val result = sut.calculate(fromStatus, transaction, selectedToken = selectedToken)

        // The token branch normally yields LoadedExtended, but on Left we fall back to the
        // eth-specific Loaded fee — mirroring the exception path.
        assertThat(result.isRight()).isTrue()
        result.onRight { dexFeeResult ->
            assertThat(dexFeeResult.transactionFee).isInstanceOf(TransactionFeeResult.Loaded::class.java)
        }
        coVerify(exactly = 1) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = gas,
                gasPrice = any(),
            )
        }
    }

    @Test
    fun `EVM DEX swap surfaces error when getFeeForTokenUseCase fails and transaction gas is null`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val selectedToken = buildSwapCurrencyStatus(
            networkRawId = ethNetwork,
            contractAddress = "0xToken",
            isCoin = false,
        ).status
        val transaction = buildDex(txValue = "1000000000000000", gas = null)

        coEvery {
            getFeeForTokenUseCase.invoke(userWallet = any(), token = any(), transactionData = any())
        } returns GetFeeError.UnknownError.left()

        val result = sut.calculate(fromStatus, transaction, selectedToken = selectedToken)

        // gas is null → the original left error is surfaced, the fallback use case is not invoked.
        assertThat(result.isLeft()).isTrue()
        result.onLeft { error ->
            assertThat(error).isEqualTo(GetFeeError.UnknownError)
        }
        coVerify(exactly = 0) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        }
    }

    @Test
    fun `EVM DEX swap raises DataError when exception path is hit and transaction gas is null`() = runTest {
        // The exception (catch) branch wraps the thrown Throwable as GetFeeError.DataError when gas
        // is null — distinct from the Either.Left branches, which surface the original Left error.
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        // txValue == null forces error("unable to get txValue") inside the catch block.
        val transaction = buildDex(txValue = null, gas = null)

        val result = sut.calculate(fromStatus, transaction)

        assertThat(result.isLeft()).isTrue()
        result.onLeft { error ->
            assertThat(error).isInstanceOf(GetFeeError.DataError::class.java)
        }
        coVerify(exactly = 0) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        }
    }

    @Test
    fun `EVM DEX swap propagates fallback error when getFeeUseCase Left and getEthSpecificFeeUseCase also Left`() =
        runTest {
            // Both the primary fee call and the eth-specific fallback fail. The fallback uses .bind(),
            // so its Left error must be surfaced verbatim.
            val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
            val gas = BigInteger.valueOf(80_000L)
            val transaction = buildDex(txValue = "1000000000000000", gas = gas)

            coEvery {
                getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
            } returns GetFeeError.UnknownError.left()

            val fallbackError = GetFeeError.DataError(IllegalStateException("eth specific failed"))
            coEvery {
                getEthSpecificFeeUseCase.invoke(
                    userWallet = any(),
                    cryptoCurrency = any(),
                    gasLimit = any(),
                    gasPrice = any(),
                )
            } returns fallbackError.left()

            val result = sut.calculate(fromStatus, transaction)

            assertThat(result.isLeft()).isTrue()
            result.onLeft { error ->
                assertThat(error).isEqualTo(fallbackError)
            }
            coVerify(exactly = 1) {
                getEthSpecificFeeUseCase.invoke(
                    userWallet = any(),
                    cryptoCurrency = any(),
                    gasLimit = gas,
                    gasPrice = any(),
                )
            }
        }

    @Test
    fun `EVM DEX swap token branch returns LoadedExtended on success and does not call fallback`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val selectedToken = buildSwapCurrencyStatus(
            networkRawId = ethNetwork,
            contractAddress = "0xToken",
            isCoin = false,
        ).status
        val transaction = buildDex(txValue = "1000000000000000")

        coEvery {
            getFeeForTokenUseCase.invoke(userWallet = any(), token = any(), transactionData = any())
        } returns mockk<TransactionFeeExtended>(relaxed = true).right()

        val result = sut.calculate(fromStatus, transaction, selectedToken = selectedToken)

        assertThat(result.isRight()).isTrue()
        result.onRight { dexFeeResult ->
            assertThat(dexFeeResult.transactionFee).isInstanceOf(TransactionFeeResult.LoadedExtended::class.java)
            assertThat(dexFeeResult.gas).isEqualTo(transaction.gas)
        }
        // On the happy token path neither the eth-specific fallback nor the native getFeeUseCase fires.
        coVerify(exactly = 0) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        }
    }

    @Test
    fun `EVM DEX swap token branch falls back to getEthSpecificFeeUseCase when exception path is hit`() = runTest {
        // selectedToken is a Token, but createTransactionExtrasUseCase fails before the token branch is
        // reached, so the exception catch fires. With gas present the eth-specific fallback applies.
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val selectedToken = buildSwapCurrencyStatus(
            networkRawId = ethNetwork,
            contractAddress = "0xToken",
            isCoin = false,
        ).status
        val gas = BigInteger.valueOf(123_000L)
        val transaction = buildDex(txValue = "1000000000000000", gas = gas)

        every {
            createTransactionExtrasUseCase.invoke(data = any(), network = any())
        } returns IllegalStateException("forced fail").left()

        coEvery {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        } returns mockk<TransactionFee.Choosable>(relaxed = true).right()

        val result = sut.calculate(fromStatus, transaction, selectedToken = selectedToken)

        assertThat(result.isRight()).isTrue()
        result.onRight { dexFeeResult ->
            // Fallback always yields Loaded, never LoadedExtended, even on the token branch.
            assertThat(dexFeeResult.transactionFee).isInstanceOf(TransactionFeeResult.Loaded::class.java)
        }
        coVerify(exactly = 1) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = gas,
                gasPrice = any(),
            )
        }
        // The token use case is never reached because extras creation throws first.
        coVerify(exactly = 0) {
            getFeeForTokenUseCase.invoke(userWallet = any(), token = any(), transactionData = any())
        }
    }

    // -------------------------------------------------------------------------
    // 12% gas patch — golden numbers
    // -------------------------------------------------------------------------

    @Test
    fun `EVM DEX swap applies 12 percent gas-limit bump on Ethereum Legacy fee`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val transaction = buildDex(txValue = "1000000000000000")

        // amount = 100_000 * 20e9 / 1e18 = 0.000002 ETH (decimals = 18)
        val rawFee = Fee.Ethereum.Legacy(
            amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.000002"), decimals = 18),
            gasLimit = BigInteger.valueOf(100_000),
            gasPrice = BigInteger.valueOf(20_000_000_000),
        )
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns TransactionFee.Single(normal = rawFee).right()

        val result = sut.calculate(fromStatus, transaction)

        assertThat(result.isRight()).isTrue()
        result.onRight { dexFeeResult ->
            val patched = (dexFeeResult.transactionFee as TransactionFeeResult.Loaded).fee
            val patchedFee = (patched as TransactionFee.Single).normal as Fee.Ethereum.Legacy
            // 100_000 * 112 / 100 = 112_000
            assertThat(patchedFee.gasLimit).isEqualTo(BigInteger.valueOf(112_000))
            // 112_000 * 20_000_000_000 / 1e18 = 0.00000224
            assertThat(patchedFee.amount.value).isEquivalentAccordingToCompareTo(BigDecimal("0.00000224"))
            // Gas is propagated for downstream consumers
            assertThat(dexFeeResult.gas).isEqualTo(transaction.gas)
        }
    }

    // -------------------------------------------------------------------------
    // Solana DEX path
    // -------------------------------------------------------------------------

    @Test
    fun `Solana DEX uses TransactionData Compiled and skips the 12 percent gas patch`() = runTest {
        mockkStatic(Base64::class)
        every { Base64.decode(any<String>(), any()) } returns ByteArray(64)
        mockkObject(SolanaTransactionHelper)
        every { SolanaTransactionHelper.removeSignaturesPlaceholders(any()) } returns ByteArray(64)

        val fromStatus = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = true)
        val transaction = buildDex(txData = "U29sYW5h")

        val rawFeeAmount = BigDecimal("0.005000")
        val rawFee: Fee = Fee.Common(
            amount = Amount(currencySymbol = "SOL", value = rawFeeAmount, decimals = 9),
        )
        val txFee = TransactionFee.Single(normal = rawFee)
        val capturedTxData = slot<TransactionData>()
        coEvery {
            getFeeUseCase.invoke(
                userWallet = any(),
                network = any(),
                transactionData = capture(capturedTxData),
            )
        } returns txFee.right()

        val result = sut.calculate(fromStatus, transaction)

        assertThat(capturedTxData.isCaptured).isTrue()
        assertThat(capturedTxData.captured).isInstanceOf(TransactionData.Compiled::class.java)
        result.onRight { dexFeeResult ->
            // No bump: Fee.Common is non-Ethereum even on the EVM path; on Solana the bump isn't
            // applied at all. The raw value is preserved.
            val patched = (dexFeeResult.transactionFee as TransactionFeeResult.Loaded).fee
            val solFee = (patched as TransactionFee.Single).normal as Fee.Common
            assertThat(solFee.amount.value).isEquivalentAccordingToCompareTo(rawFeeAmount)
            // Solana path leaves gas null (caller doesn't need it).
            assertThat(dexFeeResult.gas).isNull()
        }
    }

    @Test
    fun `Solana DEX size guard returns Left TooLargeSolanaTransactionError on Cold wallet`() = runTest {
        mockkStatic(Base64::class)
        val oversizedBytes = ByteArray(1300)
        every { Base64.decode(any<String>(), any()) } returns oversizedBytes
        mockkObject(SolanaTransactionHelper)
        every { SolanaTransactionHelper.removeSignaturesPlaceholders(any()) } returns oversizedBytes

        val coldWallet = mockk<UserWallet.Cold>(relaxed = true)
        val baseStatus = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = true)
        val fromStatus = SwapCurrencyStatus(
            userWallet = coldWallet,
            status = baseStatus.status,
            account = baseStatus.account,
        )
        val transaction = buildDex(txData = "very-long-base64-content==")

        val result = sut.calculate(fromStatus, transaction)

        assertThat(result.isLeft()).isTrue()
        result.onLeft { error ->
            assertThat(error).isEqualTo(GetFeeError.BlockchainErrors.TooLargeSolanaTransactionError)
        }
        // No fee is computed when the size guard trips
        coVerify(exactly = 0) {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        }
    }

    @Test
    fun `GIVEN fee estimation fails WHEN Solana DEX fee calculated THEN returns Left instead of throwing`() = runTest {
        // Arrange
        mockkStatic(Base64::class)
        every { Base64.decode(any<String>(), any()) } returns ByteArray(64)
        mockkObject(SolanaTransactionHelper)
        every { SolanaTransactionHelper.removeSignaturesPlaceholders(any()) } returns ByteArray(64)

        val fromStatus = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = true)
        val transaction = buildDex(txData = "U29sYW5h")
        val feeError = GetFeeError.DataError(IllegalStateException("rpc failed"))
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns feeError.left()

        // Act
        val result = sut.calculate(fromStatus, transaction)

        // Assert
        assertThat(result).isEqualTo(feeError.left())
    }

    // -------------------------------------------------------------------------
    // Bitcoin PSBT DEX path
    // -------------------------------------------------------------------------

    @Test
    fun `Bitcoin DEX reads the PSBT fee from the wallet manager and skips the gas patch`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = bitcoinNetwork, isCoin = true)
        val transaction = buildDex(txData = "cHNidP8B-base64-psbt", gas = null)

        // 1_329 satoshi embedded in the PSBT → 0.00001329 BTC (8 decimals).
        coEvery {
            walletManagersFacade.getPsbtFee(any(), any(), psbtBase64 = "cHNidP8B-base64-psbt")
        } returns BigDecimal("1329")

        val result = sut.calculate(fromStatus, transaction)

        // getFee/getEthSpecificFee must NOT be used for Bitcoin — the fee comes from the PSBT.
        coVerify(exactly = 0) {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        }
        coVerify(exactly = 0) {
            getEthSpecificFeeUseCase.invoke(userWallet = any(), cryptoCurrency = any(), gasLimit = any())
        }
        assertThat(result.isRight()).isTrue()
        result.onRight { dexFeeResult ->
            val fee = (dexFeeResult.transactionFee as TransactionFeeResult.Loaded).fee
            val btcFee = (fee as TransactionFee.Single).normal as Fee.Common
            assertThat(btcFee.amount.value).isEquivalentAccordingToCompareTo(BigDecimal("0.00001329"))
            assertThat(btcFee.amount.decimals).isEqualTo(8)
            assertThat(dexFeeResult.gas).isNull()
        }
    }

    @Test
    fun `Bitcoin DEX returns Left UnknownError when the PSBT fee cannot be derived`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = bitcoinNetwork, isCoin = true)
        val transaction = buildDex(txData = "cHNidP8B-base64-psbt", gas = null)

        coEvery { walletManagersFacade.getPsbtFee(any(), any(), any()) } returns null

        val result = sut.calculate(fromStatus, transaction)

        assertThat(result.isLeft()).isTrue()
        result.onLeft { error ->
            assertThat(error).isEqualTo(GetFeeError.UnknownError)
        }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `UTXO DEX reads the PSBT fee from the wallet manager and skips the gas patch`(
        blockchain: Blockchain,
    ) = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = blockchain.toNetworkId(), isCoin = true)
        val transaction = buildDex(txData = "cHNidP8B-base64-psbt", gas = null)

        coEvery {
            walletManagersFacade.getPsbtFee(any(), any(), psbtBase64 = "cHNidP8B-base64-psbt")
        } returns BigDecimal("1329")

        val result = sut.calculate(fromStatus, transaction)

        coVerify(exactly = 0) {
            getFeeUseCase.invoke(
                userWallet = any(),
                network = any(),
                transactionData = any(),
                spenderAddress = any(),
                isSimulateEstimation = any(),
            )
        }
        coVerify(exactly = 0) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        }
        coVerify(exactly = 1) {
            walletManagersFacade.getPsbtFee(any(), any(), psbtBase64 = "cHNidP8B-base64-psbt")
        }
        assertThat(result.isRight()).isTrue()
        result.onRight { dexFeeResult ->
            val fee = (dexFeeResult.transactionFee as TransactionFeeResult.Loaded).fee
            val utxoFee = (fee as TransactionFee.Single).normal as Fee.Common
            assertThat(utxoFee.amount.value).isEquivalentAccordingToCompareTo(BigDecimal("0.00001329"))
            assertThat(utxoFee.amount.decimals).isEqualTo(8)
            assertThat(dexFeeResult.gas).isNull()
        }
    }

    private fun provideTestModels() = listOf(
        Blockchain.Litecoin,
        Blockchain.Dogecoin,
        Blockchain.Dash,
        Blockchain.BitcoinCash,
    )

    // -------------------------------------------------------------------------
    // Integrated-approve simulated estimation override ([REDACTED_TASK_KEY])
    //
    // The end-to-end EstimateOverrideError → legacy-fallback recompute is exercised at the
    // interactor level in
    // [com.tangem.feature.swap.domain.SwapInteractorImplLoadSwapFeeTest] (which owns the
    // session-fallback state machine). Here we only assert the calculator's branch selection:
    // PermissionSettings → simulated estimation; Empty → plain getFee path.
    // -------------------------------------------------------------------------

    @Test
    fun `EVM DEX swap with PermissionSettings uses the simulated estimation path`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val transaction = buildDex(txValue = "1000000000000000")
        val permissionState = PermissionDataState.PermissionSettings(
            type = ApproveType.LIMITED,
            spenderAddress = "0xSpender",
        )

        coEvery {
            getFeeUseCase.invoke(
                userWallet = any(),
                network = any(),
                transactionData = any(),
                spenderAddress = any(),
                isSimulateEstimation = true,
            )
        } returns TransactionFee.Single(normal = ethLegacyFee()).right()

        sut.calculate(
            fromSwapCurrencyStatus = fromStatus,
            transaction = transaction,
            permissionState = permissionState,
        )

        // PermissionSettings must drive the simulated estimation (isSimulateEstimation = true) with
        // the spender carried through from the permission state.
        coVerify(exactly = 1) {
            getFeeUseCase.invoke(
                userWallet = any(),
                network = any(),
                transactionData = any(),
                spenderAddress = "0xSpender",
                isSimulateEstimation = true,
            )
        }
    }

    @Test
    fun `EVM DEX swap with Empty permission uses plain getFee path and does not simulate`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val transaction = buildDex(txValue = "1000000000000000")

        coEvery {
            getFeeUseCase.invoke(
                userWallet = any(),
                network = any(),
                transactionData = any(),
                spenderAddress = any(),
                isSimulateEstimation = false,
            )
        } returns TransactionFee.Single(normal = ethLegacyFee()).right()

        val result = sut.calculate(
            fromSwapCurrencyStatus = fromStatus,
            transaction = transaction,
            permissionState = PermissionDataState.Empty,
        )

        assertThat(result.isRight()).isTrue()
        // The simulated estimation must not be used when there is no PermissionSettings context.
        coVerify(exactly = 0) {
            getFeeUseCase.invoke(
                userWallet = any(),
                network = any(),
                transactionData = any(),
                spenderAddress = any(),
                isSimulateEstimation = true,
            )
        }
    }

    @Test
    fun `EVM DEX swap raises EstimateOverrideError without eth-specific fallback even when gas is present`() =
        runTest {
            val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
            // gas is present — the legacy fallback would normally kick in for a plain Left,
            // but an EstimateOverrideError must be raised verbatim so the model can trigger
            // the integrated-approval fallback instead of silently using the eth-specific fee.
            val transaction = buildDex(txValue = "1000000000000000", gas = BigInteger.valueOf(50_000L))
            val permissionState = PermissionDataState.PermissionSettings(
                type = ApproveType.LIMITED,
                spenderAddress = "0xSpender",
            )
            val overrideError = GetFeeError.EstimateOverrideError(
                blockchain = "ethereum",
                tokenSymbol = "USDT",
                rpcProvider = "infura",
                error = "execution reverted",
            )

            coEvery {
                getFeeUseCase.invoke(
                    userWallet = any(),
                    network = any(),
                    transactionData = any(),
                    spenderAddress = any(),
                    isSimulateEstimation = true,
                )
            } returns overrideError.left()

            val result = sut.calculate(
                fromSwapCurrencyStatus = fromStatus,
                transaction = transaction,
                permissionState = permissionState,
            )

            assertThat(result.isLeft()).isTrue()
            result.onLeft { error ->
                assertThat(error).isEqualTo(overrideError)
            }
            // The eth-specific fallback must NOT be invoked for EstimateOverrideError, even though
            // gas is present — otherwise the model would never see the override and the
            // integrated-approval fallback would not trigger.
            coVerify(exactly = 0) {
                getEthSpecificFeeUseCase.invoke(
                    userWallet = any(),
                    cryptoCurrency = any(),
                    gasLimit = any(),
                    gasPrice = any(),
                )
            }
        }

    // -------------------------------------------------------------------------
    // otherNativeFee propagation (bridge protocol fee)
    // -------------------------------------------------------------------------

    @Test
    fun `EVM DEX swap propagates otherNativeFee with native decimals when otherNativeFeeWei is set`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        // 0.5 ETH expressed in wei (1e18)
        val transaction = buildDex(
            txValue = "1000000000000000",
            otherNativeFeeWei = BigDecimal("500000000000000000"),
        )
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns TransactionFee.Single(normal = ethLegacyFee()).right()

        val result = sut.calculate(fromStatus, transaction)

        result.onRight { dexFeeResult ->
            assertThat(dexFeeResult.otherNativeFee).isEquivalentAccordingToCompareTo(BigDecimal("0.5"))
        }
    }

    @Test
    fun `EVM DEX swap returns ZERO otherNativeFee when otherNativeFeeWei is null`() = runTest {
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)
        val transaction = buildDex(txValue = "1000000000000000", otherNativeFeeWei = null)
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns TransactionFee.Single(normal = ethLegacyFee()).right()

        val result = sut.calculate(fromStatus, transaction)

        result.onRight { dexFeeResult ->
            assertThat(dexFeeResult.otherNativeFee).isEqualTo(BigDecimal.ZERO)
        }
    }

    @Test
    fun `Solana DEX swap propagates otherNativeFee using native decimals`() = runTest {
        mockkStatic(Base64::class)
        every { Base64.decode(any<String>(), any()) } returns ByteArray(64)
        mockkObject(SolanaTransactionHelper)
        every { SolanaTransactionHelper.removeSignaturesPlaceholders(any()) } returns ByteArray(64)

        val fromStatus = buildSwapCurrencyStatus(networkRawId = solanaNetwork, isCoin = true, decimals = 9)
        // 1.5 SOL expressed with 9 decimals = 1_500_000_000
        val transaction = buildDex(
            txData = "U29sYW5h",
            otherNativeFeeWei = BigDecimal("1500000000"),
        )
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns TransactionFee.Single(
            normal = Fee.Common(Amount(currencySymbol = "SOL", value = BigDecimal("0.005"), decimals = 9)),
        ).right()

        val result = sut.calculate(fromStatus, transaction)

        result.onRight { dexFeeResult ->
            assertThat(dexFeeResult.otherNativeFee).isEquivalentAccordingToCompareTo(BigDecimal("1.5"))
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun ethLegacyFee(): Fee.Ethereum.Legacy = Fee.Ethereum.Legacy(
        amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.000002"), decimals = 18),
        gasLimit = BigInteger.valueOf(100_000),
        gasPrice = BigInteger.valueOf(20_000_000_000),
    )

    private fun ethSpecificChoosableFee() = TransactionFee.Choosable(
        minimum = ethLegacyFee(),
        normal = ethLegacyFee(),
        priority = ethLegacyFee(),
    )

    private fun Either<GetFeeError, DexFeeResult>.nativeFee(): TransactionFee? =
        (getOrNull()?.transactionFee as? TransactionFeeResult.Loaded)?.fee

    // -------------------------------------------------------------------------
    // TRON
    // -------------------------------------------------------------------------

    @Test
    fun `GIVEN tron network WHEN calculate THEN tron fee path estimates fee with no evm gas`() = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(networkRawId = tronNetwork, isCoin = true)
        val transaction = buildDex(
            txValue = "5000000", // 5 TRX
            txTo = "TRouterAddress",
            txFrom = "TSenderAddress",
            txData = "a9059cbb",
        )
        val capturedTxData = slot<TransactionData>()
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = capture(capturedTxData))
        } returns mockk<TransactionFee.Single>(relaxed = true).right()

        // Act
        val result = sut.calculate(fromStatus, transaction)

        // Assert
        assertThat(result.isRight()).isTrue()
        assertThat(capturedTxData.captured).isInstanceOf(TransactionData.Uncompiled::class.java)
        result.onRight { dexFeeResult ->
            // TRON path carries no EVM gas and applies no gas-limit bump.
            assertThat(dexFeeResult.gas).isNull()
        }
        // No eth-specific fallback on the TRON path.
        coVerify(exactly = 0) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        }
    }

    @Test
    fun `GIVEN sponsored sold token WHEN calculate gasless THEN quotes the swap paid in the sold token`() =
        runTest {
            // Arrange
            val fromStatus = buildSwapCurrencyStatus(
                networkRawId = tronNetwork,
                contractAddress = TRON_USDT,
                isCoin = false,
            )
            val transaction = buildDex(
                txData = "0x4C279D6B",
                txTo = "TRouter",
                txFrom = "TSender",
                allowanceContract = "TSpender",
            )
            val feeExtended = mockk<TransactionFeeExtended>()
            coEvery { isTronGaslessSupportedUseCase(any(), any()) } returns true
            coEvery { getTronGaslessFeeUseCase.forSwap(any(), any(), any()) } returns feeExtended.right()

            // Act
            val result = sut.calculate(
                fromSwapCurrencyStatus = fromStatus,
                transaction = transaction,
                isGasless = true,
            )

            // Assert
            val transactionFee = result.getOrNull()?.transactionFee as? TransactionFeeResult.LoadedExtended
            assertThat(transactionFee?.fee).isSameInstanceAs(feeExtended)
            val userWalletId = fromStatus.userWalletId
            val soldToken = fromStatus.currency as CryptoCurrency.Token
            coVerify(exactly = 1) {
                getTronGaslessFeeUseCase.forSwap(
                    userWalletId = userWalletId,
                    swap = TronGaslessSwap(
                        fromAddress = "TSender",
                        tokenContract = TRON_USDT,
                        amount = BigInteger.TEN.pow(18),
                        routerAddress = "TRouter",
                        callDataHex = "4c279d6b",
                        spenderAddress = "TSpender",
                    ),
                    feeToken = soldToken,
                )
            }
            coVerify(exactly = 0) { getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any()) }
        }

    @Test
    fun `GIVEN deposit transfer WHEN calculate gasless THEN quotes a transfer to the deposit, not a swap`() =
        runTest {
            // Arrange
            val fromStatus = tronUsdtStatus()
            val transaction = depositTransfer()
            val transferTx = mockk<TransactionData.Uncompiled>()
            val feeExtended = mockk<TransactionFeeExtended>()
            val amountSlot = slot<Amount>()
            coEvery { isTronGaslessSupportedUseCase(any(), any()) } returns true
            coEvery {
                createTransferTransactionUseCase(
                    amount = capture(amountSlot),
                    memo = null,
                    destination = TronTransferFixtures.DEPOSIT,
                    userWalletId = any(),
                    network = any(),
                )
            } returns transferTx.right()
            coEvery { getTronGaslessFeeUseCase(any(), any(), any()) } returns feeExtended.right()

            // Act
            val result = sut.calculate(
                fromSwapCurrencyStatus = fromStatus,
                transaction = transaction,
                isGasless = true,
            )

            // Assert
            val transactionFee = result.getOrNull()?.transactionFee as? TransactionFeeResult.LoadedExtended
            assertThat(transactionFee?.fee).isSameInstanceAs(feeExtended)
            assertThat(amountSlot.captured.value).isEqualTo(BigDecimal.ONE.setScale(6))
            val userWalletId = fromStatus.userWalletId
            val soldToken = fromStatus.currency as CryptoCurrency.Token
            coVerify(exactly = 1) {
                getTronGaslessFeeUseCase(
                    userWalletId = userWalletId,
                    transactionData = transferTx,
                    feeToken = soldToken,
                )
            }
            coVerify(exactly = 0) { getTronGaslessFeeUseCase.forSwap(any(), any(), any()) }
        }

    @Test
    fun `GIVEN toggle off and deposit transfer WHEN calculate gasless THEN quotes a swap`() = runTest {
        // Arrange
        every { swapFeatureToggles.isTronGaslessTransferEnabled } returns false
        val feeExtended = mockk<TransactionFeeExtended>()
        coEvery { isTronGaslessSupportedUseCase(any(), any()) } returns true
        coEvery { getTronGaslessFeeUseCase.forSwap(any(), any(), any()) } returns feeExtended.right()

        // Act
        val result = sut.calculate(
            fromSwapCurrencyStatus = tronUsdtStatus(),
            transaction = depositTransfer(),
            isGasless = true,
        )

        // Assert
        val transactionFee = result.getOrNull()?.transactionFee as? TransactionFeeResult.LoadedExtended
        assertThat(transactionFee?.fee).isSameInstanceAs(feeExtended)
        coVerify(exactly = 1) { getTronGaslessFeeUseCase.forSwap(any(), any(), any()) }
        coVerify(exactly = 0) { getTronGaslessFeeUseCase(any(), any(), any()) }
    }

    private fun tronUsdtStatus() = buildSwapCurrencyStatus(
        networkRawId = tronNetwork,
        contractAddress = TRON_USDT,
        isCoin = false,
        decimals = 6,
    )

    private fun depositTransfer() = buildDex(
        txData = TronTransferFixtures.serializedContractCall(
            callData = TronTransferFixtures.transferCallData(
                destination = TronTransferFixtures.DEPOSIT,
                amountBaseUnits = 1_000_000L,
            ),
        ),
        txTo = TRON_USDT,
        txFrom = TronTransferFixtures.SENDER,
    )

    @Test
    fun `GIVEN sold token not sponsored WHEN calculate gasless THEN no supported tokens`() = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(
            networkRawId = tronNetwork,
            contractAddress = TRON_USDT,
            isCoin = false,
        )
        coEvery { isTronGaslessSupportedUseCase(any(), any()) } returns false

        // Act
        val result = sut.calculate(
            fromSwapCurrencyStatus = fromStatus,
            transaction = buildDex(txData = "4c279d6b", txTo = "TRouter", txFrom = "TSender"),
            isGasless = true,
        )

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(GetFeeError.GaslessError.NoSupportedTokensFound)
        coVerify(exactly = 0) { getTronGaslessFeeUseCase.forSwap(any(), any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideTronReapprovalModels")
    fun `GIVEN allowance too high for sold token WHEN calculate gasless THEN reapproval leaves compensations`(
        model: TronReapprovalModel,
    ) = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(
            networkRawId = tronNetwork,
            contractAddress = TRON_USDT,
            isCoin = false,
        )
        val refusal = GetFeeError.GaslessError.TronAllowanceTooHigh(
            balance = model.balance,
            required = BigDecimal("1.3"),
            allowance = BigDecimal.ONE,
            allowances = model.allowances,
        )
        coEvery { isTronGaslessSupportedUseCase(any(), any()) } returns true
        coEvery { getTronGaslessFeeUseCase.forSwap(any(), any(), any()) } returns refusal.left()
        val approveFee = model.approveCompensation?.let { compensation ->
            mockk<TransactionFeeExtended> { every { transactionFee.normal.amount.value } returns compensation }
        }
        coEvery { getTronGaslessFeeUseCase.forApprove(any(), any(), any()) } returns
            (approveFee?.right() ?: GetFeeError.UnknownError.left())

        // Act
        val result = sut.calculate(
            fromSwapCurrencyStatus = fromStatus,
            transaction = buildDex(
                txData = "4c279d6b",
                txTo = "TRouter",
                txFrom = "TSender",
                allowanceContract = "TSpender",
            ),
            isGasless = true,
        )

        // Assert
        val expectedReapproval = model.expectedAmount?.let { amount ->
            GetFeeError.TronReapproval(spenderAddress = "TSpender", amount = amount.setScale(18))
        }
        assertThat(result.leftOrNull()).isEqualTo(refusal.copy(reapproval = expectedReapproval))
    }

    @Test
    fun `GIVEN allowance too high paid in another token WHEN calculate gasless THEN refusal has no reapproval`() =
        runTest {
            // Arrange
            val fromStatus = buildSwapCurrencyStatus(
                networkRawId = tronNetwork,
                contractAddress = TRON_USDT,
                isCoin = false,
            )
            val selectedToken = buildSwapCurrencyStatus(
                networkRawId = tronNetwork,
                contractAddress = "TOtherToken",
                isCoin = false,
            ).status
            val refusal = GetFeeError.GaslessError.TronAllowanceTooHigh(
                balance = BigDecimal.ONE,
                required = BigDecimal("1.3"),
                allowance = BigDecimal.ONE,
            )
            coEvery { getTronGaslessFeeUseCase.forSwap(any(), any(), any()) } returns refusal.left()

            // Act
            val result = sut.calculate(
                fromSwapCurrencyStatus = fromStatus,
                transaction = buildDex(txData = "4c279d6b", txTo = "TRouter", txFrom = "TSender"),
                selectedToken = selectedToken,
                isGasless = true,
            )

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(refusal)
            coVerify(exactly = 0) { getTronGaslessFeeUseCase.forApprove(any(), any(), any()) }
        }

    @ParameterizedTest
    @MethodSource("provideTronGaslessNativeCostModels")
    fun `GIVEN route costs native TRX WHEN calculate gasless THEN network not supported`(
        model: TronGaslessNativeCostModel,
    ) = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(
            networkRawId = tronNetwork,
            contractAddress = TRON_USDT,
            isCoin = false,
        )
        coEvery { isTronGaslessSupportedUseCase(any(), any()) } returns true

        // Act
        val result = sut.calculate(
            fromSwapCurrencyStatus = fromStatus,
            transaction = buildDex(
                txValue = model.txValue,
                otherNativeFeeWei = model.otherNativeFeeWei,
                txData = "4c279d6b",
                txTo = "TRouter",
                txFrom = "TSender",
            ),
            isGasless = true,
        )

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(GetFeeError.GaslessError.NetworkIsNotSupported)
        coVerify(exactly = 0) { getTronGaslessFeeUseCase.forSwap(any(), any(), any()) }
    }

    @Test
    fun `GIVEN zero native balance WHEN calculateYield THEN falls back to getEthSpecificFeeUseCase`() = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = false, yieldSupplyActive = true)
        val gas = BigInteger.valueOf(871_439L)
        val transaction = buildDex(gas = gas, allowanceContract = "0xSpender")
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal.ZERO
        coEvery {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        } returns ethSpecificChoosableFee().right()

        // Act
        val result = sut.calculateYield(fromStatus, transaction, yieldModuleAddress = "0xYieldModule")

        // Assert
        assertThat(result.nativeFee()).isEqualTo(yieldBump(ethSpecificChoosableFee()))
        coVerify(exactly = 1) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = gas,
                gasPrice = any(),
            )
        }
        coVerify(exactly = 0) {
            getFeeUseCase.invoke(
                userWallet = any(),
                network = any(),
                transactionData = any<TransactionData>(),
            )
        }
    }

    @Test
    fun `GIVEN the node refuses to estimate WHEN calculateYield THEN falls back to getEthSpecificFeeUseCase`() =
        runTest {
            // Arrange
            val fromStatus =
                buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = false, yieldSupplyActive = true)
            val gas = BigInteger.valueOf(871_439L)
            val transaction = buildDex(txData = "0xa9059cbb", gas = gas, allowanceContract = "0xSpender")
            coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("0.0001")
            every {
                createTransactionExtrasUseCase.invoke(
                    callData = any(),
                    network = any(),
                    gasLimit = any(),
                    nonce = any(),
                )
            } returns mockk<TransactionExtras>(relaxed = true).right()
            coEvery {
                getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
            } returns GetFeeError.UnknownError.left()
            coEvery {
                getEthSpecificFeeUseCase.invoke(
                    userWallet = any(),
                    cryptoCurrency = any(),
                    gasLimit = any(),
                    gasPrice = any(),
                )
            } returns ethSpecificChoosableFee().right()

            // Act
            val result = sut.calculateYield(fromStatus, transaction, yieldModuleAddress = "0xYieldModule")

            // Assert
            assertThat(result.nativeFee()).isEqualTo(yieldBump(ethSpecificChoosableFee()))
            coVerify(exactly = 1) {
                getEthSpecificFeeUseCase.invoke(
                    userWallet = any(),
                    cryptoCurrency = any(),
                    gasLimit = gas,
                    gasPrice = any(),
                )
            }
        }

    @Test
    fun `GIVEN estimate succeeds WHEN calculateYield THEN fee gets the 40 percent yield gas margin`() = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = false, yieldSupplyActive = true)
        val transaction = buildDex(txData = "0xa9059cbb", allowanceContract = "0xSpender")
        every {
            createTransactionExtrasUseCase.invoke(callData = any(), network = any(), gasLimit = any(), nonce = any())
        } returns mockk<TransactionExtras>(relaxed = true).right()
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns TransactionFee.Single(normal = ethLegacyFee()).right()

        // Act
        val result = sut.calculateYield(fromStatus, transaction, yieldModuleAddress = "0xYieldModule")

        // Assert
        val fee = result.nativeFee() as TransactionFee.Single
        assertThat(fee).isEqualTo(yieldBump(TransactionFee.Single(normal = ethLegacyFee())))
        assertThat((fee.normal as Fee.Ethereum.Legacy).gasLimit).isEqualTo(BigInteger.valueOf(140_000))
    }

    @Test
    fun `GIVEN txFrom is the module WHEN calculateYield THEN the fee is estimated from the user's own address`() =
        runTest {
            val fromStatus =
                buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = false, yieldSupplyActive = true)
            val transaction = buildDex(
                txData = "0xa9059cbb",
                txFrom = "0xYieldModule",
                allowanceContract = "0xSpender",
            )
            every {
                createTransactionExtrasUseCase.invoke(
                    callData = any(),
                    network = any(),
                    gasLimit = any(),
                    nonce = any(),
                )
            } returns mockk<TransactionExtras>(relaxed = true).right()
            val capturedTxData = slot<TransactionData>()
            coEvery {
                getFeeUseCase.invoke(
                    userWallet = any(),
                    network = any(),
                    transactionData = capture(capturedTxData),
                )
            } returns TransactionFee.Single(normal = ethLegacyFee()).right()

            // Act
            val result = sut.calculateYield(fromStatus, transaction, yieldModuleAddress = "0xYieldModule")

            // Assert
            assertThat(result.isRight()).isTrue()
            val uncompiled = capturedTxData.captured as TransactionData.Uncompiled
            assertThat(uncompiled.sourceAddress).isEqualTo("0xTestAddress")
            assertThat(uncompiled.destinationAddress).isEqualTo("0xYieldModule")
        }

    @Test
    fun `GIVEN zero native balance and no gas in quote WHEN calculateYield THEN raises`() = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = false, yieldSupplyActive = true)
        val transaction = buildDex(gas = null, allowanceContract = "0xSpender")
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal.ZERO

        // Act
        val result = sut.calculateYield(fromStatus, transaction, yieldModuleAddress = "0xYieldModule")

        // Assert
        assertThat(result.isLeft()).isTrue()
        coVerify(exactly = 0) {
            getEthSpecificFeeUseCase.invoke(
                userWallet = any(),
                cryptoCurrency = any(),
                gasLimit = any(),
                gasPrice = any(),
            )
        }
    }

    @ParameterizedTest
    @MethodSource("provideEstimationErrorModels")
    fun `GIVEN yield swap estimation fails WHEN calculateYield THEN fallback only for errors other than revert`(
        model: EstimationErrorModel,
    ) = runTest {
        // Arrange
        val fromStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = false, yieldSupplyActive = true)
        val gas = BigInteger.valueOf(448_000L)
        val transaction = buildDex(txData = "0xa9059cbb", gas = gas, allowanceContract = "0xSpender")
        val sdkError = if (model.isWrapped) BlockchainSdkError.WrappedThrowable(model.sdkError) else model.sdkError
        val estimationError = GetFeeError.DataError(sdkError)
        every {
            createTransactionExtrasUseCase.invoke(callData = any(), network = any(), gasLimit = any(), nonce = any())
        } returns mockk<TransactionExtras>(relaxed = true).right()
        coEvery {
            getFeeUseCase.invoke(userWallet = any(), network = any(), transactionData = any())
        } returns estimationError.left()
        coEvery {
            getEthSpecificFeeUseCase.invoke(userWallet = any(), cryptoCurrency = any(), gasLimit = any(), gasPrice = any())
        } returns TransactionFee.Choosable(
            minimum = ethLegacyFee(),
            normal = ethLegacyFee(),
            priority = ethLegacyFee(),
        ).right()

        // Act
        val result = sut.calculateYield(fromStatus, transaction, yieldModuleAddress = "0xYieldModule")

        // Assert
        if (model.isFallbackExpected) {
            assertThat(result.getOrNull()?.transactionFee).isInstanceOf(TransactionFeeResult.Loaded::class.java)
        } else {
            assertThat(result.leftOrNull()).isEqualTo(estimationError)
        }
        coVerify(exactly = if (model.isFallbackExpected) 1 else 0) {
            getEthSpecificFeeUseCase.invoke(userWallet = any(), cryptoCurrency = any(), gasLimit = gas, gasPrice = any())
        }
    }

    data class EstimationErrorModel(
        val sdkError: BlockchainSdkError,
        val isFallbackExpected: Boolean,
        val isWrapped: Boolean = true,
    )

    private fun provideEstimationErrorModels() = listOf(
        EstimationErrorModel(
            sdkError = BlockchainSdkError.Ethereum.ExecutionReverted(code = 3, message = "execution reverted: BAL#402"),
            isFallbackExpected = false,
        ),
        EstimationErrorModel(
            sdkError = BlockchainSdkError.Ethereum.ExecutionReverted(code = 3, message = "execution reverted"),
            isFallbackExpected = false,
            isWrapped = false,
        ),
        EstimationErrorModel(
            sdkError = BlockchainSdkError.Ethereum.Api(
                code = -32000,
                message = "insufficient funds for gas * price + value",
            ),
            isFallbackExpected = true,
        ),
        EstimationErrorModel(
            sdkError = BlockchainSdkError.CustomError("Unknown response format"),
            isFallbackExpected = true,
        ),
    )

    private fun provideTronGaslessNativeCostModels() = listOf(
        TronGaslessNativeCostModel(txValue = "5000000", otherNativeFeeWei = null),
        TronGaslessNativeCostModel(txValue = "0", otherNativeFeeWei = BigDecimal("1000000")),
    )

    private fun provideTronReapprovalModels() = listOf(
        // Swap compensation 0.3 with a 10% margin: 1 - 0.33 - 0.1
        TronReapprovalModel(
            balance = BigDecimal.ONE,
            approveCompensation = BigDecimal("0.1"),
            expectedAmount = BigDecimal("0.57"),
        ),
        // The approval quote failed, so the swap compensation stands in for it: 1 - 0.33 - 0.3
        TronReapprovalModel(
            balance = BigDecimal.ONE,
            approveCompensation = null,
            expectedAmount = BigDecimal("0.37"),
        ),
        // The router allowance stays after the approval: 1 - 0.33 - 0.1 - 0.2
        TronReapprovalModel(
            balance = BigDecimal.ONE,
            approveCompensation = BigDecimal("0.1"),
            allowances = mapOf("TRouter" to BigDecimal("0.2"), "TSpender" to BigDecimal("0.8")),
            expectedAmount = BigDecimal("0.37"),
        ),
        // Capped by the swap amount of 1
        TronReapprovalModel(
            balance = BigDecimal("5"),
            approveCompensation = BigDecimal("0.1"),
            expectedAmount = BigDecimal.ONE,
        ),
        // Nothing is left for the swap
        TronReapprovalModel(
            balance = BigDecimal("0.5"),
            approveCompensation = BigDecimal("0.3"),
            expectedAmount = null,
        ),
    )

    data class TronReapprovalModel(
        val balance: BigDecimal,
        val approveCompensation: BigDecimal?,
        val expectedAmount: BigDecimal?,
        val allowances: Map<String, BigDecimal> = emptyMap(),
    )

    data class TronGaslessNativeCostModel(val txValue: String, val otherNativeFeeWei: BigDecimal?)

    // -------------------------------------------------------------------------
    // EVM gasless (isGasless = true)
    // -------------------------------------------------------------------------

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EvmGasless {

        // Rebuilt per test: the outer tearDown's clearAllMocks wipes the stubs of these fixture mocks
        private lateinit var fromToken: SwapCurrencyStatus

        @BeforeEach
        fun setUpFromToken() {
            fromToken = buildSwapCurrencyStatus(
                networkRawId = ethNetwork,
                contractAddress = USDT_CONTRACT,
                isCoin = false,
                decimals = 6,
            )
        }
        private val nativeFee = TransactionFee.Single(normal = ethLegacyFee())
        private val tokenFee = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(normal = ethLegacyFee()),
            feeTokenId = mockk(relaxed = true),
            gaslessProtocolData = GaslessProtocolData.Evm,
        )
        private val approvalTransaction: TransactionData.Uncompiled = mockk()

        @Test
        fun `GIVEN coin swap WHEN calculate gasless THEN network is not supported`() = runTest {
            // Arrange
            val fromCoin = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true)

            // Act
            val result = sut.calculate(fromCoin, buildDex(), isGasless = true)

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(GetFeeError.GaslessError.NetworkIsNotSupported)
            coVerify(exactly = 0) { getFeeForGaslessUseCase.invoke(any(), any(), any(), any(), any(), any(), any()) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN swap carrying native coin WHEN calculate gasless THEN network is not supported`(
            transaction: ExpressTransactionModel.DEX,
        ) = runTest {
            // Act
            val result = sut.calculate(fromToken, transaction, isGasless = true)

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(GetFeeError.GaslessError.NetworkIsNotSupported)
            coVerify(exactly = 0) { getFeeForGaslessUseCase.invoke(any(), any(), any(), any(), any(), any(), any()) }
        }

        private fun provideTestModels() = listOf(
            buildDex(txValue = "1000000000000000"),
            buildDex(otherNativeFeeWei = BigDecimal("1000")),
        )

        @Test
        fun `GIVEN no fee token and no approve WHEN calculate gasless THEN auto fee for the router call is returned as is`() =
            runTest {
                // Arrange
                val transaction = buildDex(txTo = "0xRouter")
                val capturedTxData = slot<TransactionData>()
                coEvery {
                    getFeeForGaslessUseCase.invoke(
                        userWallet = any(),
                        network = any(),
                        transactionData = capture(capturedTxData),
                        sentAmount = any(),
                        sentCurrencyStatus = any(),
                        approval = null,
                        onNativeFeePreferred = any(),
                    )
                } returns tokenFee.right()

                // Act
                val result = sut.calculate(fromToken, transaction, isGasless = true)

                // Assert
                val fee = (result.getOrNull()!!.transactionFee as TransactionFeeResult.LoadedExtended).fee
                assertThat(fee).isEqualTo(tokenFee)
                val txData = capturedTxData.captured as TransactionData.Uncompiled
                assertThat(txData.destinationAddress).isEqualTo("0xRouter")
                assertThat(txData.amount.type).isEqualTo(AmountType.Coin)
                assertThat(txData.amount.value).isEquivalentAccordingToCompareTo(BigDecimal.ZERO)
            }

        @Test
        fun `GIVEN auto fee resolves to native coin WHEN calculate gasless THEN swap fee gets the DEX gas margin`() =
            runTest {
                // Arrange
                val nativeFeeExtended = TransactionFeeExtended(
                    transactionFee = nativeFee,
                    feeTokenId = mockk(relaxed = true),
                    nativeFee = nativeFee,
                )
                coEvery {
                    getFeeForGaslessUseCase.invoke(any(), any(), any(), any(), any(), any(), any())
                } returns nativeFeeExtended.right()

                // Act
                val result = sut.calculate(fromToken, buildDex(), isGasless = true)

                // Assert
                val patchedFee = dexBump(nativeFee)
                val fee = (result.getOrNull()!!.transactionFee as TransactionFeeResult.LoadedExtended).fee
                assertThat(fee).isEqualTo(nativeFeeExtended.copy(transactionFee = patchedFee, nativeFee = patchedFee))
            }

        @Test
        fun `GIVEN selected fee token WHEN calculate gasless THEN fee is quoted in that token`() = runTest {
            // Arrange
            val selectedToken = buildSwapCurrencyStatus(
                networkRawId = ethNetwork,
                contractAddress = "0xUsdc",
                isCoin = false,
            ).status
            coEvery {
                getFeeForTokenUseCase.invoke(
                    userWallet = any(),
                    token = selectedToken.currency,
                    transactionData = any(),
                    sentAmount = any(),
                    approval = null,
                )
            } returns tokenFee.right()

            // Act
            val result = sut.calculate(fromToken, buildDex(), selectedToken = selectedToken, isGasless = true)

            // Assert
            val fee = (result.getOrNull()!!.transactionFee as TransactionFeeResult.LoadedExtended).fee
            assertThat(fee).isEqualTo(tokenFee)
            coVerify(exactly = 0) { getFeeForGaslessUseCase.invoke(any(), any(), any(), any(), any(), any(), any()) }
        }

        @ParameterizedTest
        @MethodSource("approveTypes")
        fun `GIVEN integrated approve WHEN calculate gasless THEN approval is built for the spender and passed on`(
            model: ApproveTypeModel,
        ) = runTest {
            // Arrange
            val transaction = buildDex()
            val permissionState = PermissionDataState.PermissionSettings(type = model.type, spenderAddress = SPENDER)
            coEvery {
                createApprovalTransactionUseCase.invoke(
                    cryptoCurrencyStatus = fromToken.status,
                    userWalletId = fromToken.userWalletId,
                    amount = model.expectedAmount,
                    contractAddress = USDT_CONTRACT,
                    spenderAddress = SPENDER,
                )
            } returns approvalTransaction.right()
            val capturedTxData = slot<TransactionData>()
            coEvery {
                getFeeForGaslessUseCase.invoke(
                    userWallet = any(),
                    network = any(),
                    transactionData = capture(capturedTxData),
                    sentAmount = any(),
                    sentCurrencyStatus = any(),
                    approval = GaslessApproval(spenderAddress = SPENDER, approvalTransaction = approvalTransaction),
                    onNativeFeePreferred = any(),
                )
            } returns tokenFee.right()

            // Act
            val result = sut.calculate(fromToken, transaction, permissionState = permissionState, isGasless = true)

            // Assert
            assertThat(result.isRight()).isTrue()
            // The allowance override needs a token amount: the SDK takes the token contract from it
            val txData = capturedTxData.captured as TransactionData.Uncompiled
            assertThat(txData.amount.type).isInstanceOf(AmountType.Token::class.java)
        }

        private fun approveTypes() = listOf(
            // buildDex swaps exactly 1 token, which a limited approve grants
            ApproveTypeModel(type = ApproveType.LIMITED, expectedAmount = BigDecimal.ONE),
            ApproveTypeModel(type = ApproveType.UNLIMITED, expectedAmount = null),
        )

        @Test
        fun `GIVEN approve transaction cannot be built WHEN calculate gasless THEN data error`() = runTest {
            // Arrange
            val error = IllegalStateException("approve")
            val permissionState = PermissionDataState.PermissionSettings(
                type = ApproveType.LIMITED,
                spenderAddress = SPENDER,
            )
            coEvery {
                createApprovalTransactionUseCase.invoke(
                    cryptoCurrencyStatus = any(),
                    userWalletId = any(),
                    amount = any(),
                    contractAddress = any(),
                    spenderAddress = any(),
                )
            } returns error.left()

            // Act
            val result = sut.calculate(fromToken, buildDex(), permissionState = permissionState, isGasless = true)

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(GetFeeError.DataError(error))
            coVerify(exactly = 0) { getFeeForGaslessUseCase.invoke(any(), any(), any(), any(), any(), any(), any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldGasless {

        private lateinit var fromYieldToken: SwapCurrencyStatus
        private val wrappedSwapCallData: SmartContractCallData = mockk()
        private val swapExtras: TransactionExtras = mockk()
        private val gaslessFee = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(normal = ethLegacyFee()),
            feeTokenId = mockk(relaxed = true),
            gaslessProtocolData = GaslessProtocolData.Evm,
        )
        private val yieldSwap = buildDex(
            txData = DEX_CALL_DATA,
            txTo = DEX_ROUTER,
            allowanceContract = DEX_SPENDER,
        )

        @BeforeEach
        fun setUpYieldSwap() {
            fromYieldToken = buildSwapCurrencyStatus(
                networkRawId = ethNetwork,
                contractAddress = YIELD_TOKEN_CONTRACT,
                isCoin = false,
                decimals = 6,
                yieldSupplyActive = true,
            )
            coEvery {
                wrapYieldSwapCallDataWithUpgradeUseCase.invoke(userWalletId = any(), network = any(), callData = any())
            } returns wrappedSwapCallData
            every {
                createTransactionExtrasUseCase.invoke(
                    callData = wrappedSwapCallData,
                    network = any(),
                    gasLimit = any(),
                    nonce = any(),
                )
            } returns swapExtras.right()
            coEvery {
                getFeeForTokenUseCase.invoke(
                    userWallet = any(),
                    token = any(),
                    transactionData = any(),
                    sentAmount = any(),
                    approval = any(),
                )
            } returns gaslessFee.right()
            coEvery {
                getFeeForGaslessUseCase.invoke(
                    userWallet = any(),
                    network = any(),
                    transactionData = any(),
                    sentAmount = any(),
                    sentCurrencyStatus = any(),
                    approval = any(),
                    onNativeFeePreferred = any(),
                )
            } returns gaslessFee.right()
        }

        @Test
        fun `GIVEN yield swap WHEN calculateYieldGasless THEN module swaps through the router with the express spender`() =
            runTest {
                // Arrange
                val swapCallData = slot<SmartContractCallData>()
                coEvery {
                    wrapYieldSwapCallDataWithUpgradeUseCase.invoke(
                        userWalletId = any(),
                        network = any(),
                        callData = capture(swapCallData),
                    )
                } returns wrappedSwapCallData

                // Act
                sut.calculateYieldGasless(
                    fromSwapCurrencyStatus = fromYieldToken,
                    transaction = yieldSwap,
                    yieldModuleAddress = YIELD_MODULE,
                    selectedToken = null,
                )

                // Assert
                val expected = EthereumYieldSupplySwapCallData(
                    tokenIn = YIELD_TOKEN_CONTRACT,
                    amountIn = BigInteger.valueOf(1_000_000),
                    target = DEX_ROUTER,
                    spender = DEX_SPENDER,
                    swapData = DEX_CALL_DATA.removePrefix("0x").hexToBytes(),
                )
                assertThat(swapCallData.captured.data).isEqualTo(expected.data)
            }

        @Test
        fun `GIVEN fee token selected WHEN calculateYieldGasless THEN token fee is quoted for the module swap`() =
            runTest {
                // Arrange
                val feeToken = buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = false).status

                // Act
                val result = sut.calculateYieldGasless(
                    fromSwapCurrencyStatus = fromYieldToken,
                    transaction = yieldSwap,
                    yieldModuleAddress = YIELD_MODULE,
                    selectedToken = feeToken,
                )

                // Assert
                val expectedTransaction = expectedModuleSwap()
                assertThat(result.loadedFee()).isEqualTo(gaslessFee)
                coVerify {
                    getFeeForTokenUseCase.invoke(
                        userWallet = fromYieldToken.userWallet,
                        token = feeToken.currency as CryptoCurrency.Token,
                        transactionData = expectedTransaction,
                        sentAmount = BigDecimal.ONE,
                        approval = null,
                    )
                }
            }

        @Test
        fun `GIVEN no fee token WHEN calculateYieldGasless THEN auto fee is quoted for the module swap`() = runTest {
            // Act
            val result = sut.calculateYieldGasless(
                fromSwapCurrencyStatus = fromYieldToken,
                transaction = yieldSwap,
                yieldModuleAddress = YIELD_MODULE,
                selectedToken = null,
            )

            // Assert
            val expectedTransaction = expectedModuleSwap()
            val network = fromYieldToken.currency.network
            assertThat(result.loadedFee()).isEqualTo(gaslessFee)
            coVerify {
                getFeeForGaslessUseCase.invoke(
                    userWallet = fromYieldToken.userWallet,
                    network = network,
                    transactionData = expectedTransaction,
                    sentAmount = BigDecimal.ONE,
                    sentCurrencyStatus = fromYieldToken.status,
                    approval = null,
                    onNativeFeePreferred = any(),
                )
            }
        }

        @Test
        fun `GIVEN fee resolves to native coin WHEN calculateYieldGasless THEN fee gets the 40 percent yield gas margin`() =
            runTest {
                // Arrange
                val nativeFee = TransactionFee.Single(normal = ethLegacyFee())
                val nativeFeeExtended = TransactionFeeExtended(
                    transactionFee = nativeFee,
                    feeTokenId = mockk(relaxed = true),
                    nativeFee = nativeFee,
                )
                coEvery {
                    getFeeForGaslessUseCase.invoke(any(), any(), any(), any(), any(), any(), any())
                } returns nativeFeeExtended.right()

                // Act
                val result = sut.calculateYieldGasless(
                    fromSwapCurrencyStatus = fromYieldToken,
                    transaction = yieldSwap,
                    yieldModuleAddress = YIELD_MODULE,
                    selectedToken = null,
                )

                // Assert
                val patchedFee = yieldBump(nativeFee)
                assertThat(result.loadedFee())
                    .isEqualTo(nativeFeeExtended.copy(transactionFee = patchedFee, nativeFee = patchedFee))
            }

        @ParameterizedTest
        @MethodSource("provideModuleErrorModels")
        fun `GIVEN module call data cannot be built WHEN calculateYieldGasless THEN returns mapped error`(
            model: ModuleErrorModel,
        ) = runTest {
            // Arrange
            coEvery {
                wrapYieldSwapCallDataWithUpgradeUseCase.invoke(userWalletId = any(), network = any(), callData = any())
            } throws model.error

            // Act
            val result = sut.calculateYieldGasless(
                fromSwapCurrencyStatus = fromYieldToken,
                transaction = yieldSwap,
                yieldModuleAddress = YIELD_MODULE,
                selectedToken = null,
            )

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(model.expected)
        }

        @ParameterizedTest
        @MethodSource("provideUnsupportedSwapModels")
        fun `GIVEN swap gasless cannot run WHEN calculateYieldGasless THEN no fee is quoted`(
            model: UnsupportedSwapModel,
        ) = runTest {
            // Act
            val result = sut.calculateYieldGasless(
                fromSwapCurrencyStatus = model.fromStatus(fromYieldToken),
                transaction = model.transaction,
                yieldModuleAddress = YIELD_MODULE,
                selectedToken = null,
            )

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(model.expected)
            coVerify(exactly = 0) {
                getFeeForGaslessUseCase.invoke(
                    userWallet = any(),
                    network = any(),
                    transactionData = any(),
                    sentAmount = any(),
                    sentCurrencyStatus = any(),
                    approval = any(),
                    onNativeFeePreferred = any(),
                )
            }
        }

        private fun provideModuleErrorModels(): List<ModuleErrorModel> {
            val unexpected = IllegalStateException("payload too large")
            return listOf(
                ModuleErrorModel(
                    case = "module cannot be upgraded",
                    error = YieldModuleUpgradeUnavailableException(currentImplementation = "0xOld"),
                    expected = GetFeeError.GaslessError.ModuleUpdateUnavailable,
                ),
                ModuleErrorModel(
                    case = "module version is unknown",
                    error = YieldModuleVersionIndeterminateException(reason = "rpc error"),
                    expected = GetFeeError.GaslessError.ModuleUpdateUnavailable,
                ),
                ModuleErrorModel(
                    case = "unexpected error",
                    error = unexpected,
                    expected = GetFeeError.GaslessError.DataError(unexpected),
                ),
            )
        }

        private fun provideUnsupportedSwapModels() = listOf(
            UnsupportedSwapModel(
                case = "no express spender",
                transaction = buildDex(txData = DEX_CALL_DATA, txTo = DEX_ROUTER, allowanceContract = null),
                expected = GetFeeError.UnknownError,
            ),
            UnsupportedSwapModel(
                case = "swap sends native coin",
                transaction = yieldSwap.copy(txValue = "1000000000000000"),
                expected = GetFeeError.GaslessError.NetworkIsNotSupported,
            ),
            UnsupportedSwapModel(
                case = "bridge fee in native coin",
                transaction = yieldSwap.copy(otherNativeFeeWei = BigDecimal.ONE),
                expected = GetFeeError.GaslessError.NetworkIsNotSupported,
            ),
            UnsupportedSwapModel(
                case = "no wallet address",
                transaction = yieldSwap,
                fromStatus = { status -> status.also { every { it.status.value.networkAddress } returns null } },
                expected = GetFeeError.UnknownError,
            ),
            UnsupportedSwapModel(
                case = "sold currency is a coin",
                transaction = yieldSwap,
                fromStatus = { buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true) },
                expected = GetFeeError.GaslessError.NetworkIsNotSupported,
            ),
        )

        private fun expectedModuleSwap() = TransactionData.Uncompiled(
            amount = BigDecimal.ONE.convertToSdkAmount(fromYieldToken.status),
            fee = null,
            sourceAddress = WALLET_ADDRESS,
            destinationAddress = YIELD_MODULE,
            extras = swapExtras,
        )

        private fun Either<GetFeeError, DexFeeResult>.loadedFee(): TransactionFeeExtended? =
            (getOrNull()?.transactionFee as? TransactionFeeResult.LoadedExtended)?.fee
    }

    data class ModuleErrorModel(val case: String, val error: Throwable, val expected: GetFeeError) {
        override fun toString(): String = case
    }

    data class UnsupportedSwapModel(
        val case: String,
        val transaction: ExpressTransactionModel.DEX,
        val expected: GetFeeError,
        val fromStatus: (SwapCurrencyStatus) -> SwapCurrencyStatus = { it },
    ) {
        override fun toString(): String = case
    }

    data class ApproveTypeModel(
        val type: ApproveType,
        val expectedAmount: BigDecimal?,
    )

    private fun buildDex(
        txData: String = "dGVzdA==",
        txValue: String? = "0",
        toAmount: BigDecimal = BigDecimal("0.5"),
        otherNativeFeeWei: BigDecimal? = null,
        gas: BigInteger? = BigInteger.valueOf(21_000L),
        txTo: String = "0xRecipient",
        txFrom: String = "0xSender",
        allowanceContract: String? = null,
    ): ExpressTransactionModel.DEX = ExpressTransactionModel.DEX(
        fromAmount = SwapAmount(BigDecimal.ONE, 18),
        toAmount = SwapAmount(toAmount, 18),
        txValue = txValue,
        txId = "tx-id-123",
        txTo = txTo,
        txExtraId = null,
        txFrom = txFrom,
        txData = txData,
        otherNativeFeeWei = otherNativeFeeWei,
        gas = gas,
        allowanceContract = allowanceContract,
    )

    private companion object {
        const val TRON_USDT = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"
        const val USDT_CONTRACT = "0xUsdt"
        const val SPENDER = "0xSpender"
        const val YIELD_MODULE = "0xYieldModule"
        const val WALLET_ADDRESS = "0xTestAddress"
        const val YIELD_TOKEN_CONTRACT = "0x1111111111111111111111111111111111111111"
        const val DEX_ROUTER = "0x2222222222222222222222222222222222222222"
        const val DEX_SPENDER = "0x3333333333333333333333333333333333333333"
        const val DEX_CALL_DATA = "0x0102"
    }
}