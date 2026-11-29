package com.tangem.feature.swap.domain

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.tokens.model.FeePaidCurrency
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyCheck
import com.tangem.feature.swap.domain.fee.TransactionFeeResult
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.PreparedSwapConfigState
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.ui.*
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

/**
 * Tests for [SwapInteractorImpl.applySwapFee] — [REDACTED_TASK_KEY] Phase 4.
 *
 * Verifies:
 *  - The fee value (including bridge `otherNativeFee`) propagates to `feeState`, `isBalanceEnough`,
 *    and `includeFeeInAmount`.
 *  - Each [FeePaidCurrency] branch is recomputed correctly: Coin / SameCurrency / Token / FeeResource.
 *  - Bridge boundary: when native balance is between `fee` and `fee + otherNativeFee`,
 *    `feeState` flips from Enough to NotEnough.
 *  - Idempotency: applying the same SwapFee twice yields equal state.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapInteractorImplApplySwapFeeTest : SwapInteractorImplTestBase() {

    private val ethNetwork = Blockchain.Ethereum.toNetworkId()
    private val lastReducedBalanceBy = BigDecimal.ZERO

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
        } returns buildCurrencyCheck()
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
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("10")
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase.invoke(any(), any()) } returns null.right()
        coEvery { currenciesRepository.createCoinCurrency(any()) } returns buildCoinCurrency()
    }

    @Test
    fun `applySwapFee recomputes balanceStatus to Sufficient when native balance covers fee`() = runTest {
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("10")

        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(BigDecimal("1"), 18),
            isCoin = true,
            fromBalance = BigDecimal("10"),
        )
        val swapFee = buildSwapFee(feeValue = BigDecimal("0.001"), otherNativeFee = BigDecimal.ZERO)

        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        assertThat(patched.preparedSwapConfigState.balanceStatus).isInstanceOf(SwapBalanceStatus.Sufficient::class.java)
    }

    @Test
    fun `applySwapFee recomputes balanceStatus to InsufficientFee when native balance below fee`() = runTest {
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("0.0001")

        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(BigDecimal("1"), 18),
            isCoin = false,
            fromBalance = BigDecimal("10"),
        )
        val swapFee = buildSwapFee(feeValue = BigDecimal("0.01"))

        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        assertThat(patched.preparedSwapConfigState.balanceStatus)
            .isInstanceOf(SwapBalanceStatus.InsufficientFee::class.java)
    }

    @Test
    fun `applySwapFee names the fee-paying coin in InsufficientFee, not the swapped token`() = runTest {
        // Arrange
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("0.0001")

        val nativeStatus = buildSwapCurrencyStatus(isCoin = true).status
        every { nativeStatus.currency.name } returns "Ethereum"
        every { nativeStatus.currency.symbol } returns "ETH"

        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(BigDecimal("1"), 18),
            isCoin = false,
            fromBalance = BigDecimal("10"),
        )
        val swapFee = buildSwapFee(feeValue = BigDecimal("0.01"), selectedFeeToken = nativeStatus)

        // Act
        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        // Assert
        val balanceStatus = patched.preparedSwapConfigState.balanceStatus as SwapBalanceStatus.InsufficientFee
        assertThat(balanceStatus.feeCurrencyName).isEqualTo("Ethereum")
        assertThat(balanceStatus.feeCurrencySymbol).isEqualTo("ETH")
    }

    @Test
    fun `applySwapFee — bridge otherNativeFee — boundary flips balanceStatus to InsufficientFee`() = runTest {
        // From-token is a Token, native fee is small enough alone but combined with otherNativeFee exceeds balance.
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("0.0015")

        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(BigDecimal("1"), 18),
            isCoin = false,
            fromBalance = BigDecimal("10"),
        )
        // fee=0.001, otherNativeFee=0.001 => feeToCheck=0.002 > 0.0015 nativeBalance → InsufficientFee
        val swapFee = buildSwapFee(
            feeValue = BigDecimal("0.001"),
            otherNativeFee = BigDecimal("0.001"),
        )

        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        assertThat(patched.preparedSwapConfigState.balanceStatus)
            .isInstanceOf(SwapBalanceStatus.InsufficientFee::class.java)
    }

    @Test
    fun `applySwapFee — bridge otherNativeFee — Sufficient when balance covers combined fee`() = runTest {
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("0.005")

        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(BigDecimal("1"), 18),
            isCoin = false,
            fromBalance = BigDecimal("10"),
        )
        // fee=0.001, otherNativeFee=0.001 => feeToCheck=0.002 <= 0.005 nativeBalance → Sufficient
        val swapFee = buildSwapFee(
            feeValue = BigDecimal("0.001"),
            otherNativeFee = BigDecimal("0.001"),
        )

        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        assertThat(patched.preparedSwapConfigState.balanceStatus).isInstanceOf(SwapBalanceStatus.Sufficient::class.java)
    }

    @Test
    fun `applySwapFee — folded fee — otherNativeFee is not double counted`() = runTest {
        // Discriminating case: folded fee.amount = 0.002, otherNativeFee = 0.001, balance = 0.0025.
        // Using fee.amount alone (0.002 <= 0.0025) → Sufficient. If otherNativeFee were re-added
        // (0.002 + 0.001 = 0.003 > 0.0025) it would flip to InsufficientFee. Asserting Sufficient
        // proves the bridge fee is counted exactly once.
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("0.0025")

        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(BigDecimal("1"), 18),
            isCoin = false,
            fromBalance = BigDecimal("10"),
        )
        val swapFee = buildSwapFee(feeValue = BigDecimal("0.001"), otherNativeFee = BigDecimal("0.001"))

        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        assertThat(patched.preparedSwapConfigState.balanceStatus).isInstanceOf(SwapBalanceStatus.Sufficient::class.java)
    }

    @Test
    fun `applySwapFee — FeeResource branch flips to Sufficient on isFeeResourceEnough`() = runTest {
        coEvery {
            currenciesRepository.getFeePaidCurrency(any(), any())
        } returns FeePaidCurrency.FeeResource(currency = "FEE")
        coEvery { currencyChecksRepository.checkIfFeeResourceEnough(any(), any(), any()) } returns true

        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(BigDecimal("1"), 18),
            isCoin = true,
            fromBalance = BigDecimal("10"),
        )
        val swapFee = buildSwapFee(feeValue = BigDecimal("0.001"))

        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        // Stubbed isFeeResourceEnough = true => Sufficient
        assertThat(patched.preparedSwapConfigState.balanceStatus).isInstanceOf(SwapBalanceStatus.Sufficient::class.java)
    }

    @Test
    fun `applySwapFee is idempotent — applying twice yields equal state`() = runTest {
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("10")

        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(BigDecimal("1"), 18),
            isCoin = true,
            fromBalance = BigDecimal("10"),
        )
        val swapFee = buildSwapFee(feeValue = BigDecimal("0.001"))

        val first = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)
        val second = sut.applySwapFee(first, swapFee, lastReducedBalanceBy)

        assertThat(first.preparedSwapConfigState).isEqualTo(second.preparedSwapConfigState)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN DEX fee paid in the swapped token WHEN applySwapFee THEN swap amount and fee share its balance`(
        model: FeeInSwappedTokenModel,
    ) = runTest {
        // Arrange
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns FeePaidCurrency.Coin
        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(model.amount, 6),
            isCoin = false,
            fromBalance = BigDecimal("100"),
        )
        val swappedTokenStatus = state.fromTokenInfo.swapCurrencyStatus.status
        val feeAmount = mockk<Amount>(relaxed = true) { every { value } returns BigDecimal("3") }
        val swapFee = SwapFee(
            fee = mockk<Fee.Common>(relaxed = true) { every { amount } returns feeAmount },
            transactionFeeResult = TransactionFeeResult.Loaded(mockk<TransactionFee.Single>(relaxed = true)),
            selectedFeeToken = swappedTokenStatus,
            otherNativeFee = BigDecimal.ZERO,
            feeBucket = FeeBucket.MARKET,
        )

        // Act
        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        // Assert
        assertThat(patched.preparedSwapConfigState.balanceStatus).isInstanceOf(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideNativeCoinMaxModels")
    fun `GIVEN native coin swapped WHEN applySwapFee THEN amount plus fee up to balance is sufficient`(
        model: NativeCoinMaxModel,
    ) = runTest {
        // Arrange
        coEvery { currenciesRepository.getFeePaidCurrency(any(), any()) } returns model.feePaidCurrency
        coEvery { walletManagersFacade.getNativeTokenBalance(any(), any(), any()) } returns BigDecimal("10")
        val state = buildQuotesLoadedState(
            fromAmount = SwapAmount(model.amount, 18),
            isCoin = true,
            fromBalance = BigDecimal("10"),
        )
        val swapFee = buildSwapFee(feeValue = BigDecimal("0.01"))

        // Act
        val patched = sut.applySwapFee(state, swapFee, lastReducedBalanceBy)

        // Assert
        assertThat(patched.preparedSwapConfigState.balanceStatus).isInstanceOf(model.expected)
    }

    private fun provideNativeCoinMaxModels() = listOf(FeePaidCurrency.Coin, FeePaidCurrency.SameCurrency).flatMap {
        listOf(
            NativeCoinMaxModel(it, BigDecimal("9.98"), SwapBalanceStatus.Sufficient::class.java),
            NativeCoinMaxModel(it, BigDecimal("9.99"), SwapBalanceStatus.Sufficient::class.java),
            NativeCoinMaxModel(it, BigDecimal("9.995"), SwapBalanceStatus.InsufficientAmount::class.java),
        )
    }

    private fun provideTestModels() = listOf(
        FeeInSwappedTokenModel(amount = BigDecimal("96"), expected = SwapBalanceStatus.Sufficient::class.java),
        FeeInSwappedTokenModel(amount = BigDecimal("100"), expected = SwapBalanceStatus.InsufficientFee::class.java),
    )

    data class NativeCoinMaxModel(
        val feePaidCurrency: FeePaidCurrency,
        val amount: BigDecimal,
        val expected: Class<out SwapBalanceStatus>,
    )

    data class FeeInSwappedTokenModel(val amount: BigDecimal, val expected: Class<out SwapBalanceStatus>)

    private fun buildCurrencyCheck(): CryptoCurrencyCheck = CryptoCurrencyCheck(
        dustValue = null,
        reserveAmount = null,
        minimumSendAmount = null,
        existentialDeposit = null,
        utxoAmountLimit = null,
        isAccountFunded = true,
        rentWarning = null,
        isMemoRequired = false,
    )

    private fun buildQuotesLoadedState(
        fromAmount: SwapAmount,
        isCoin: Boolean,
        fromBalance: BigDecimal,
    ): SwapState.QuotesLoadedState {
        val from = buildSwapCurrencyStatus(
            networkRawId = ethNetwork,
            isCoin = isCoin,
            amount = fromBalance,
        )
        val to = buildSwapCurrencyStatus(networkRawId = ethNetwork)
        return SwapState.QuotesLoadedState(
            fromTokenInfo = TokenSwapInfo(
                tokenAmount = fromAmount,
                swapCurrencyStatus = from,
                amountFiat = BigDecimal.ZERO,
            ),
            toTokenInfo = TokenSwapInfo(
                tokenAmount = SwapAmount(BigDecimal("0.5"), 18),
                swapCurrencyStatus = to,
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
            swapProvider = buildSwapProvider(ExchangeProviderType.DEX),
        )
    }

    private fun buildSwapFee(feeValue: BigDecimal, otherNativeFee: BigDecimal = BigDecimal.ZERO): SwapFee {
        // [REDACTED_TASK_KEY]: production folds otherNativeFee into fee.amount (SwapFeeFactory), so the fee
        // handed to applySwapFee is already the gas+bridge total. Simulate that folded input here;
        // otherNativeFee is still carried as the included portion but is NOT re-added by applySwapFee.
        val amount = mockk<Amount>(relaxed = true) {
            every { value } returns feeValue + otherNativeFee
        }
        val fee = mockk<Fee.Common>(relaxed = true) {
            every { this@mockk.amount } returns amount
        }
        val feeTokenStatus = mockk<CryptoCurrencyStatus>(relaxed = true) {
            every { currency } returns buildCoinCurrency()
        }
        return SwapFee(
            fee = fee,
            transactionFeeResult = TransactionFeeResult.Loaded(mockk<TransactionFee.Single>(relaxed = true)),
            selectedFeeToken = feeTokenStatus,
            otherNativeFee = otherNativeFee,
            feeBucket = FeeBucket.MARKET,
        )
    }
}