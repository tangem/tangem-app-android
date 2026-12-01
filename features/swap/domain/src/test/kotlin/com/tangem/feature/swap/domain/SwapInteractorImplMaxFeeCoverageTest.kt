package com.tangem.feature.swap.domain

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.tokens.model.FeePaidCurrency
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyCheck
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTxType
import com.tangem.feature.swap.domain.models.domain.PreparedSwapConfigState
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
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
            name = "GIVEN DEX coin max WHEN applySwapFee THEN insufficient amount as with the toggle off",
            expected = SwapBalanceStatus.InsufficientAmount,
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
    )

    private fun feeAdjusted(value: String) = SwapBalanceStatus.FeeAdjustedAmount(adjustedAmount = value.toSwapAmount())

    /** Amounts are compared by value, not scale. */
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
        swapDataModel = null,
        currencyCheck = null,
        validationResult = null,
        minAdaValue = null,
        swapProvider = buildSwapProvider(model.providerType),
        txType = model.txType,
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
        val balance: BigDecimal = BigDecimal("1.0"),
        val nativeBalance: BigDecimal = balance,
        val enteredAmount: String = "1.0",
        val quotedAmount: String = enteredAmount,
        val isFeeInSwappedToken: Boolean = false,
        val fee: BigDecimal = BigDecimal("0.01"),
        val decimals: Int = DECIMALS,
    ) {
        override fun toString() = name
    }

    private companion object {
        const val DECIMALS = 18
    }
}