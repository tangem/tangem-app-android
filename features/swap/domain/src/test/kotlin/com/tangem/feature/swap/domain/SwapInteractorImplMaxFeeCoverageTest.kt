package com.tangem.feature.swap.domain

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.tokens.model.FeePaidCurrency
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyCheck
import com.tangem.domain.walletmanager.model.RentData
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.ExpressTxType
import com.tangem.feature.swap.domain.models.domain.PreparedSwapConfigState
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.models.ui.PriceImpact
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.models.ui.TokenSwapInfo
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.every
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapInteractorImplMaxFeeCoverageTest : SwapInteractorImplTestBase() {

    private val ethNetwork = Blockchain.Ethereum.toNetworkId()

    @BeforeEach
    fun setup() {
        coEvery {
            getCurrencyCheckUseCase.invoke(
                userWalletId = any(),
                currencyStatus = any(),
                feeCurrencyStatus = any(),
                amount = any(),
                fee = any(),
                feeCurrencyBalanceAfterTransaction = any(),
                recipientAddress = any(),
            )
        } returns noWarningsCurrencyCheck
        coEvery {
            validateTransactionUseCase.invoke(
                amount = any(),
                fee = any(),
                memo = any(),
                destination = any(),
                userWalletId = any(),
                network = any(),
            )
        } returns Unit.right()
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase.invoke(any(), any()) } returns null.right()
        coEvery { currenciesRepository.createCoinCurrency(any()) } returns buildCoinCurrency()
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
    }

    @ParameterizedTest
    @ProvideTestModels
    fun applySwapFee(model: MaxFeeCoverageModel) = runTest {
        // Arrange
        every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns model.isToggleOn
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns model.nativeBalance
        coEvery { walletManagersFacade.getRentInfo(any(), any()) } returns model.rentExemption?.let { exemption ->
            RentData(rent = BigDecimal("0.000001"), exemptionAmount = exemption)
        }
        val state = buildQuotesLoadedState(model)
        val selectedFeeToken = if (model.isFeeInSwappedToken) {
            state.fromTokenInfo.swapCurrencyStatus.status
        } else {
            buildSwapCurrencyStatus(networkRawId = ethNetwork, isCoin = true, amount = model.nativeBalance).status
        }
        val fee = buildSwapFee(feeValue = model.fee, selectedFeeToken = selectedFeeToken)

        // Act
        val result = sut.applySwapFee(
            state = state,
            fee = fee,
            lastReducedBalanceBy = BigDecimal.ZERO,
            enteredAmount = SwapAmount(BigDecimal(model.enteredAmount), model.decimals),
        )

        // Assert
        assertThat(result.preparedSwapConfigState.balanceStatus.normalized()).isEqualTo(model.expected.normalized())
    }

    private fun provideTestModels() = listOf(
        MaxFeeCoverageModel(
            name = "GIVEN DEX coin max WHEN quoted as entered THEN cut by the fee and a fifth of it",
            providerType = ExchangeProviderType.DEX,
            expected = feeAdjusted("0.988"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX_BRIDGE coin max WHEN quoted as entered THEN cut by the fee and a fifth of it",
            providerType = ExchangeProviderType.DEX_BRIDGE,
            expected = feeAdjusted("0.988"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN CEX coin max WHEN quoted as entered THEN cut by exactly the fee",
            providerType = ExchangeProviderType.CEX,
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN CEX coin max quoted minus a higher fee WHEN fee dropped THEN cut by exactly the new fee",
            providerType = ExchangeProviderType.CEX,
            quotedAmount = "0.98",
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN CEX coin max quoted minus the fee WHEN fee unchanged THEN stays cut",
            providerType = ExchangeProviderType.CEX,
            quotedAmount = "0.99",
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN CEX token max with an over-precise same-token fee WHEN applySwapFee THEN cut rounds down",
            providerType = ExchangeProviderType.CEX,
            isCoin = false,
            balance = BigDecimal("100"),
            enteredAmount = "100",
            isFeeInSwappedToken = true,
            decimals = 6,
            fee = BigDecimal("0.030721290842754749490372635843314296"),
            expected = SwapBalanceStatus.FeeAdjustedAmount(SwapAmount(BigDecimal("99.969278"), 6)),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN CEX coin amount that fits beside the fee WHEN applySwapFee THEN sufficient",
            providerType = ExchangeProviderType.CEX,
            enteredAmount = "0.5",
            expected = SwapBalanceStatus.Sufficient,
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX quote with txType SEND coin max WHEN quoted as entered THEN cut by exactly the fee",
            txType = ExpressTxType.SEND,
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN CEX token max with fee in the same token WHEN applySwapFee THEN cut by exactly the fee",
            providerType = ExchangeProviderType.CEX,
            isCoin = false,
            balance = BigDecimal("100"),
            enteredAmount = "100",
            isFeeInSwappedToken = true,
            fee = BigDecimal("3"),
            expected = feeAdjusted("97"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX coin max quoted minus the fee WHEN fee unchanged THEN quoted amount kept",
            quotedAmount = "0.99",
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX coin max quoted minus a lower fee WHEN fee rose THEN cut by the new fee and a fifth of it",
            quotedAmount = "0.995",
            expected = feeAdjusted("0.988"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX coin max cut with headroom WHEN fee rose within it THEN quoted amount kept",
            quotedAmount = "0.988",
            fee = BigDecimal("0.011"),
            expected = feeAdjusted("0.988"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX coin max quoted minus a higher fee WHEN fee dropped THEN quoted amount kept",
            quotedAmount = "0.98",
            expected = feeAdjusted("0.98"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN coin max on a network with rent WHEN quoted as entered THEN drains to zero without headroom",
            rentExemption = BigDecimal("0.1"),
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN coin max on a network with rent WHEN quote leaves change below the exemption THEN drains to zero",
            quotedAmount = "0.988",
            rentExemption = BigDecimal("0.1"),
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN coin max on a network with rent WHEN quote leaves zero THEN quoted amount kept",
            quotedAmount = "0.99",
            rentExemption = BigDecimal("0.1"),
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX coin amount that fits beside the fee WHEN applySwapFee THEN sufficient",
            enteredAmount = "0.5",
            quotedAmount = "0.5",
            expected = SwapBalanceStatus.Sufficient,
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX coin balance not above the fee WHEN applySwapFee THEN insufficient amount",
            fee = BigDecimal("1.5"),
            expected = SwapBalanceStatus.InsufficientAmount,
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX token max with fee in the same token WHEN applySwapFee THEN cut by the fee and a fifth of it",
            isCoin = false,
            balance = BigDecimal("100"),
            enteredAmount = "100",
            quotedAmount = "100",
            isFeeInSwappedToken = true,
            fee = BigDecimal("3"),
            expected = feeAdjusted("96.4"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX token max with an over-precise fee in the same token WHEN applySwapFee THEN cut rounds down",
            isCoin = false,
            balance = BigDecimal("100"),
            enteredAmount = "100",
            quotedAmount = "100",
            isFeeInSwappedToken = true,
            decimals = 6,
            fee = BigDecimal("0.030721290842754749490372635843314296"),
            expected = SwapBalanceStatus.FeeAdjustedAmount(SwapAmount(BigDecimal("99.963133"), 6)),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX yield-module send max with fee in the same token WHEN applySwapFee THEN cut by exactly the fee",
            isCoin = false,
            isYieldModuleSend = true,
            balance = BigDecimal("100"),
            enteredAmount = "100",
            quotedAmount = "100",
            isFeeInSwappedToken = true,
            fee = BigDecimal("3"),
            expected = feeAdjusted("97"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN DEX token max with fee in the coin WHEN applySwapFee THEN not cut",
            isCoin = false,
            balance = BigDecimal("100"),
            nativeBalance = BigDecimal("0.5"),
            enteredAmount = "100",
            quotedAmount = "100",
            expected = SwapBalanceStatus.Sufficient,
        ),
        MaxFeeCoverageModel(
            name = "GIVEN toggle off AND DEX coin max WHEN applySwapFee THEN insufficient amount as before",
            isToggleOn = false,
            expected = SwapBalanceStatus.InsufficientAmount,
        ),
        MaxFeeCoverageModel(
            name = "GIVEN toggle off AND CEX coin max WHEN applySwapFee THEN cut by the fee as before",
            isToggleOn = false,
            providerType = ExchangeProviderType.CEX,
            expected = feeAdjusted("0.99"),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN toggle off AND DEX yield-module send max with fee in the same token WHEN applySwapFee " +
                "THEN insufficient fee as before",
            isToggleOn = false,
            isCoin = false,
            isYieldModuleSend = true,
            balance = BigDecimal("100"),
            enteredAmount = "100",
            isFeeInSwappedToken = true,
            fee = BigDecimal("3"),
            expected = SwapBalanceStatus.InsufficientFee(feeCurrencyName = "", feeCurrencySymbol = ""),
        ),
        MaxFeeCoverageModel(
            name = "GIVEN toggle off AND DEX yield-module send that fits beside the fee WHEN applySwapFee THEN sufficient",
            isToggleOn = false,
            isCoin = false,
            isYieldModuleSend = true,
            balance = BigDecimal("100"),
            enteredAmount = "50",
            isFeeInSwappedToken = true,
            fee = BigDecimal("3"),
            expected = SwapBalanceStatus.Sufficient,
        ),
    )

    private fun feeAdjusted(value: String) = SwapBalanceStatus.FeeAdjustedAmount(adjustedAmount = value.toSwapAmount())

    /** Amounts are compared by value, not scale: a kept quote and a computed cut differ only in scale. */
    private fun SwapBalanceStatus.normalized(): SwapBalanceStatus = when (this) {
        is SwapBalanceStatus.FeeAdjustedAmount -> copy(
            adjustedAmount = adjustedAmount.copy(value = adjustedAmount.value.stripTrailingZeros()),
        )
        else -> this
    }

    private fun String.toSwapAmount() = SwapAmount(value = BigDecimal(this), decimals = DECIMALS)

    private fun buildQuotesLoadedState(model: MaxFeeCoverageModel) = SwapState.QuotesLoadedState(
        fromTokenInfo = TokenSwapInfo(
            tokenAmount = SwapAmount(BigDecimal(model.quotedAmount), model.decimals),
            swapCurrencyStatus = buildSwapCurrencyStatus(
                networkRawId = ethNetwork,
                isCoin = model.isCoin,
                amount = model.balance,
                decimals = model.decimals,
                yieldSupplyActive = model.isYieldModuleSend,
            ),
            amountFiat = BigDecimal.ZERO,
        ),
        toTokenInfo = TokenSwapInfo(
            tokenAmount = SwapAmount(BigDecimal("0.5"), DECIMALS),
            swapCurrencyStatus = buildSwapCurrencyStatus(networkRawId = ethNetwork),
            amountFiat = BigDecimal.ZERO,
        ),
        priceImpact = PriceImpact.Empty,
        preparedSwapConfigState = PreparedSwapConfigState(
            balanceStatus = SwapBalanceStatus.Pending,
            hasOutgoingTransaction = false,
        ),
        permissionState = PermissionDataState.Empty,
        swapDataModel = if (model.isYieldModuleSend) yieldModuleTransferSwapData() else null,
        currencyCheck = null,
        validationResult = null,
        minAdaValue = null,
        swapProvider = buildSwapProvider(model.providerType),
        txType = model.txType,
    )

    /** A provider transaction addressed to the swapped token, carrying a plain ERC-20 `transfer`. */
    private fun yieldModuleTransferSwapData() = SwapDataModel(
        toTokenAmount = SwapAmount(BigDecimal("0.5"), DECIMALS),
        transaction = ExpressTransactionModel.DEX(
            fromAmount = SwapAmount(BigDecimal("100"), DECIMALS),
            toAmount = SwapAmount(BigDecimal("0.5"), DECIMALS),
            txValue = "0",
            txId = "tx-id",
            txTo = TOKEN_CONTRACT,
            txExtraId = null,
            txFrom = "0xFrom",
            txData = "0x$TRANSFER_SELECTOR$RECIPIENT_WORD$AMOUNT_WORD",
            otherNativeFeeWei = null,
            gas = BigInteger.valueOf(21_000L),
            allowanceContract = null,
        ),
    )

    private val noWarningsCurrencyCheck = CryptoCurrencyCheck(
        dustValue = null,
        reserveAmount = null,
        minimumSendAmount = null,
        existentialDeposit = null,
        utxoAmountLimit = null,
        isAccountFunded = true,
        rentWarning = null,
        isMemoRequired = false,
    )

    data class MaxFeeCoverageModel(
        val name: String,
        val expected: SwapBalanceStatus,
        val isToggleOn: Boolean = true,
        val providerType: ExchangeProviderType = ExchangeProviderType.DEX,
        val txType: ExpressTxType? = null,
        val isCoin: Boolean = true,
        val isYieldModuleSend: Boolean = false,
        val balance: BigDecimal = BigDecimal("1.0"),
        val nativeBalance: BigDecimal = balance,
        val enteredAmount: String = "1.0",
        val quotedAmount: String = enteredAmount,
        val isFeeInSwappedToken: Boolean = false,
        val fee: BigDecimal = BigDecimal("0.01"),
        val decimals: Int = DECIMALS,
        val rentExemption: BigDecimal? = null,
    ) {
        override fun toString() = name
    }

    private companion object {
        const val DECIMALS = 18
        const val TOKEN_CONTRACT = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val WORD_HEX_LENGTH = 64

        val TRANSFER_SELECTOR: String = TransferERC20TokenCallData.METHOD_ID.removePrefix("0x")
        val RECIPIENT_WORD: String = "742d35cc6634c0532925a3b844bc454e4438f44e".padStart(WORD_HEX_LENGTH, '0')
        val AMOUNT_WORD: String = BigInteger.TEN.pow(DECIMALS + 2).toString(16).padStart(WORD_HEX_LENGTH, '0')
    }
}