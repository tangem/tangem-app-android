package com.tangem.feature.swap.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createQuotesLoadedState
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.domain.fee.TransactionFeeResult
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.ui.FeeBucket
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.models.ui.SwapFee
import com.tangem.feature.swap.mcp.createToken
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

internal class SwapModelFeeForQuotedAmountTest : SwapModelTestBase() {

    private val wallet = createHotWallet(walletId = userWalletId)
    private val fromStatus = createSwapCurrencyStatus(wallet = wallet)
    private val toStatus = createSwapCurrencyStatus(currency = createToken(), wallet = wallet)

    @BeforeEach
    fun setUp() {
        clearMocks(swapInteractor, swapFeatureToggles, swapTransferInteractor)
        setUpBase()
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to toStatus)
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Left(ExpressError.UnknownError())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadFee {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN toggle WHEN fee loaded THEN fee estimated for the expected amount`(model: FeeAmountModel) = runTest {
            // Arrange
            every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns model.isToggleOn
            val feeAmount = slot<SwapAmount>()
            coEvery {
                swapInteractor.loadSwapFee(
                    quotesLoadedState = any(),
                    fromStatus = any(),
                    toStatus = any(),
                    amount = capture(feeAmount),
                    swapData = any(),
                    selectedFeeToken = any(),
                    isGasless = false,
                    txType = any(),
                )
            } returns swapFee().right()
            val swapModel = createLoadedModel(
                providerType = model.providerType,
                isYieldModuleSend = model.isYieldModuleSend,
            )

            // Act
            swapModel.feeSelectorRepository.loadFee()

            // Assert
            assertThat(feeAmount.captured).isEqualTo(model.expectedFeeAmount)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN integrated approval AND toggle WHEN fee loaded THEN approval sized for the expected amount`(
            model: FeeAmountModel,
        ) = runTest {
            // Arrange
            every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns model.isToggleOn
            coEvery {
                swapInteractor.loadSwapFee(any(), any(), any(), any(), any(), any(), isGasless = false, txType = any())
            } returns swapFee().right()
            val approvalAmount = slot<BigDecimal>()
            coEvery {
                swapInteractor.loadIntegratedApprovalData(
                    fromStatus = any(),
                    spenderAddress = any(),
                    approveType = any(),
                    approvalAmount = capture(approvalAmount),
                )
            } returns GetFeeError.UnknownError.left()
            val swapModel = createLoadedModel(
                providerType = model.providerType,
                permissionState = permissionSettings(),
                isYieldModuleSend = model.isYieldModuleSend,
            )

            // Act
            swapModel.feeSelectorRepository.loadFee()

            // Assert
            assertThat(approvalAmount.captured).isEqualTo(model.expectedFeeAmount.value)
        }

        private fun provideTestModels() = feeAmountModels()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadFeeExtended {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN toggle WHEN extended fee loaded THEN fee estimated for the expected amount`(
            model: FeeAmountModel,
        ) = runTest {
            // Arrange
            every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns model.isToggleOn
            val feeAmount = slot<SwapAmount>()
            coEvery {
                swapInteractor.loadSwapFee(
                    quotesLoadedState = any(),
                    fromStatus = any(),
                    toStatus = any(),
                    amount = capture(feeAmount),
                    swapData = any(),
                    selectedFeeToken = any(),
                    isGasless = any(),
                    txType = any(),
                )
            } returns GetFeeError.UnknownError.left()
            val swapModel = createLoadedModel(
                providerType = model.providerType,
                isYieldModuleSend = model.isYieldModuleSend,
            )

            // Act
            swapModel.feeSelectorRepository.loadFeeExtended(selectedToken = null)

            // Assert
            assertThat(feeAmount.captured).isEqualTo(model.expectedFeeAmount)
        }

        // DEX extended fee needs the gasless DEX setup
        private fun provideTestModels() = feeAmountModels().filter { it.providerType == ExchangeProviderType.CEX }
    }

    private fun feeAmountModels() = listOf(
        FeeAmountModel(
            name = "GIVEN toggle on AND DEX THEN the quoted amount its swap data was built for",
            isToggleOn = true,
            providerType = ExchangeProviderType.DEX,
            expectedFeeAmount = SwapAmount(BigDecimal(QUOTED), DECIMALS),
        ),
        FeeAmountModel(
            name = "GIVEN toggle on AND DEX yield-module send THEN the entered amount, as for CEX",
            isToggleOn = true,
            providerType = ExchangeProviderType.DEX,
            isYieldModuleSend = true,
            expectedFeeAmount = SwapAmount(BigDecimal(ENTERED), DECIMALS),
        ),
        FeeAmountModel(
            name = "GIVEN toggle on AND CEX THEN the entered amount, as in Send",
            isToggleOn = true,
            providerType = ExchangeProviderType.CEX,
            expectedFeeAmount = SwapAmount(BigDecimal(ENTERED), DECIMALS),
        ),
        FeeAmountModel(
            name = "GIVEN toggle off AND DEX THEN the entered amount",
            isToggleOn = false,
            providerType = ExchangeProviderType.DEX,
            expectedFeeAmount = SwapAmount(BigDecimal(ENTERED), DECIMALS),
        ),
        FeeAmountModel(
            name = "GIVEN toggle off AND CEX THEN the entered amount",
            isToggleOn = false,
            providerType = ExchangeProviderType.CEX,
            expectedFeeAmount = SwapAmount(BigDecimal(ENTERED), DECIMALS),
        ),
    )

    /** The entered amount arrives as the deeplink amount, the way the screen receives one from outside. */
    private fun createLoadedModel(
        providerType: ExchangeProviderType,
        permissionState: PermissionDataState = PermissionDataState.Empty,
        isYieldModuleSend: Boolean = false,
    ): SwapModel {
        val provider = swapProvider(type = providerType)
        val quoteState = createQuotesLoadedState(
            provider = provider,
            fromAmount = QUOTED,
            from = if (isYieldModuleSend) yieldTokenStatus() else fromStatus,
            to = toStatus,
            permissionState = permissionState,
            swapDataModel = when {
                isYieldModuleSend -> yieldModuleTransferSwapData()
                providerType == ExchangeProviderType.DEX -> mockk<SwapDataModel>(relaxed = true)
                else -> null
            },
        )
        return createModel(params = createParams(fromAmount = BigDecimal(ENTERED))).apply {
            dataState = dataState.copy(
                selectedProvider = provider,
                lastLoadedSwapStates = mapOf(provider to quoteState),
                amount = ENTERED,
            )
        }
    }

    private fun yieldTokenStatus() = createSwapCurrencyStatus(
        currency = createToken(),
        wallet = wallet,
        value = mockk<CryptoCurrencyStatus.Loaded>(relaxed = true) {
            every { contributions } returns listOf(
                YieldSupplyContribution(
                    status = mockk<YieldSupplyStatus>(relaxed = true) { every { isActive } returns true },
                    source = StatusSource.ACTUAL,
                ),
            )
        },
    )

    /** A provider transaction addressed to the swapped token, carrying a plain ERC-20 `transfer`. */
    private fun yieldModuleTransferSwapData(): SwapDataModel {
        val recipientWord = "742d35cc6634c0532925a3b844bc454e4438f44e".padStart(WORD_HEX_LENGTH, '0')
        val amountWord = BigInteger.valueOf(990_000L).toString(WORD_HEX_RADIX).padStart(WORD_HEX_LENGTH, '0')
        val transferSelector = TransferERC20TokenCallData.METHOD_ID.removePrefix("0x")
        return SwapDataModel(
            toTokenAmount = SwapAmount(BigDecimal("0.5"), DECIMALS),
            transaction = ExpressTransactionModel.DEX(
                fromAmount = SwapAmount(BigDecimal(QUOTED), TOKEN_DECIMALS),
                toAmount = SwapAmount(BigDecimal("0.5"), DECIMALS),
                txValue = "0",
                txId = "tx-id",
                txTo = "0xdac17f958d2ee523a2206206994597c13d831ec7",
                txExtraId = null,
                txFrom = "0xFrom",
                txData = "0x$transferSelector$recipientWord$amountWord",
                otherNativeFeeWei = null,
                gas = BigInteger.valueOf(21_000L),
            ),
        )
    }

    private fun swapFee(): SwapFee {
        val fee = Fee.Common(Amount(currencySymbol = "ETH", value = BigDecimal("0.01"), decimals = DECIMALS))
        return SwapFee(
            fee = fee,
            transactionFeeResult = TransactionFeeResult.Loaded(TransactionFee.Single(normal = fee)),
            selectedFeeToken = fromStatus.status,
            otherNativeFee = BigDecimal.ZERO,
            feeBucket = FeeBucket.MARKET,
        )
    }

    data class FeeAmountModel(
        val name: String,
        val isToggleOn: Boolean,
        val providerType: ExchangeProviderType,
        val expectedFeeAmount: SwapAmount,
        val isYieldModuleSend: Boolean = false,
    ) {
        override fun toString() = name
    }

    private companion object {
        const val ENTERED = "1.0"
        const val QUOTED = "0.99"
        const val DECIMALS = 18
        const val TOKEN_DECIMALS = 6
        const val WORD_HEX_LENGTH = 64
        const val WORD_HEX_RADIX = 16
    }
}