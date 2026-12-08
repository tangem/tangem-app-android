package com.tangem.features.earn.vault.impl.product

import arrow.core.Option
import arrow.core.left
import arrow.core.none
import arrow.core.right
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.yield.supply.usecase.YieldSupplyGetDustMinAmountUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyMinAmountUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.logging.TangemLogger
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultMinDepositTest {

    private val minAmount: YieldSupplyMinAmountUseCase = mockk()
    private val supplier: SingleAccountStatusListSupplier = mockk()
    private val getSelectedAppCurrency: GetSelectedAppCurrencyUseCase = mockk()
    private val loadedValue: CryptoCurrencyStatus.Loaded = mockk()
    private val accountStatusList: AccountStatusList = mockk()
    private val loadedStatus: CryptoCurrencyStatus = mockk()
    private val userWalletId = MockUserWalletFactory.create().walletId
    private val currency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)

    private val minDeposit = VaultMinDeposit(
        minAmount = minAmount,
        dustMinAmount = YieldSupplyGetDustMinAmountUseCase(),
        getSelectedAppCurrency = getSelectedAppCurrency,
        singleAccountStatusListSupplier = supplier,
    )

    @BeforeAll
    fun mockStatics() {
        mockkObject(CryptoCurrencyStatusOperations)
        mockkObject(TangemLogger)
    }

    @AfterAll
    fun unmockStatics() {
        unmockkObject(CryptoCurrencyStatusOperations)
        unmockkObject(TangemLogger)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(minAmount, supplier, getSelectedAppCurrency, accountStatusList, loadedStatus, loadedValue)
        clearMocks(TangemLogger, answers = false)
        every { loadedStatus.value } returns loadedValue
        every { loadedStatus.currency } returns currency
        every { loadedValue.fiatRate } returns BigDecimal.ZERO
        every { getSelectedAppCurrency.invokeOrDefault() } returns flowOf(AppCurrency.Default)
        every { supplier(userWalletId) } returns flowOf(accountStatusList)
        stubStatus(accountStatusList, loadedStatus.some())
    }

    @Test
    fun `GIVEN use case returns 0_002 WHEN of THEN 0_002`() = runTest {
        // Arrange
        coEvery { minAmount(userWalletId, loadedStatus) } returns BigDecimal("0.002").right()

        // Act
        val actual = minDeposit.of(userWalletId, currency)

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("0.002"))
    }

    @Test
    fun `GIVEN known minimum WHEN of again THEN requested again`() = runTest {
        // Arrange
        coEvery { minAmount(userWalletId, loadedStatus) } returnsMany listOf(
            BigDecimal("0.002").right(),
            BigDecimal("0.003").right(),
        )
        minDeposit.of(userWalletId, currency)

        // Act
        val actual = minDeposit.of(userWalletId, currency)

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("0.003"))
        coVerify(exactly = 2) { minAmount(userWalletId, loadedStatus) }
    }

    @Test
    fun `GIVEN use case fails WHEN of THEN null logged once`() = runTest {
        // Arrange
        coEvery { minAmount(userWalletId, loadedStatus) } returns IllegalStateException("no rate").left()

        // Act
        val actual = minDeposit.of(userWalletId, currency)

        // Assert
        assertThat(actual).isNull()
        verify(exactly = 1) { TangemLogger.e(any(), any(), any()) }
    }

    @Test
    fun `GIVEN use case failed before WHEN of again THEN requested again`() = runTest {
        // Arrange
        coEvery { minAmount(userWalletId, loadedStatus) } returnsMany listOf(
            IllegalStateException("no rate").left(),
            BigDecimal("0.002").right(),
        )
        minDeposit.of(userWalletId, currency)

        // Act
        val actual = minDeposit.of(userWalletId, currency)

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("0.002"))
    }

    @Test
    fun `GIVEN no currency status WHEN of THEN null logged once`() = runTest {
        // Arrange
        stubStatus(accountStatusList, none())

        // Act
        val actual = minDeposit.of(userWalletId, currency)

        // Assert
        assertThat(actual).isNull()
        verify(exactly = 1) { TangemLogger.e(any(), any(), any()) }
    }

    @Test
    fun `GIVEN supplier never emits WHEN of THEN null after timeout`() = runTest {
        // Arrange
        every { supplier(userWalletId) } returns flow { awaitCancellation() }
        var actual: BigDecimal? = BigDecimal.ONE

        // Act
        val job = launch { actual = minDeposit.of(userWalletId, currency) }
        advanceTimeBy(9_000)
        runCurrent()
        val activeBeforeTimeout = job.isActive
        advanceTimeBy(1_500)
        runCurrent()

        // Assert
        assertThat(activeBeforeTimeout).isTrue()
        assertThat(job.isActive).isFalse()
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN loading status then loaded WHEN of THEN uses loaded status`() = runTest {
        // Arrange
        val loadingStatus: CryptoCurrencyStatus = mockk { every { value } returns CryptoCurrencyStatus.Loading }
        val loadedList: AccountStatusList = mockk()
        every { supplier(userWalletId) } returns flowOf(accountStatusList, loadedList)
        stubStatus(accountStatusList, loadingStatus.some())
        stubStatus(loadedList, loadedStatus.some())
        coEvery { minAmount(userWalletId, loadedStatus) } returns BigDecimal("0.002").right()

        // Act
        val actual = minDeposit.of(userWalletId, currency)

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("0.002"))
    }

    @Test
    fun `GIVEN dust above the fee minimum WHEN of THEN dust minimum`() = runTest {
        // Arrange
        every { loadedValue.fiatRate } returns BigDecimal("2")
        coEvery { minAmount(userWalletId, loadedStatus) } returns BigDecimal("0.002").right()

        // Act
        val actual = minDeposit.of(userWalletId, currency)

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("0.05"))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OfFee {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN selected fee WHEN of THEN minimum priced at that fee for the supply gas`(model: FeeModel) = runTest {
            // Arrange
            val nativeFee = slot<BigDecimal>()
            coEvery { minAmount(userWalletId, loadedStatus, capture(nativeFee)) } returns BigDecimal("0.05").right()

            // Act
            val actual = minDeposit.of(userWalletId, currency, model.fee)

            // Assert
            assertThat(actual).isEqualTo(BigDecimal("0.05"))
            assertThat(nativeFee.captured).isEqualToIgnoringScale(model.nativeFee)
        }

        @Test
        fun `GIVEN dust above the fee minimum WHEN of with fee THEN dust minimum`() = runTest {
            // Arrange
            every { loadedValue.fiatRate } returns BigDecimal("2")
            coEvery { minAmount(userWalletId, loadedStatus, any<BigDecimal>()) } returns BigDecimal("0.002").right()

            // Act
            val actual = minDeposit.of(userWalletId, currency, legacyFee)

            // Assert
            assertThat(actual).isEqualTo(BigDecimal("0.05"))
        }

        @Test
        fun `GIVEN use case fails WHEN of with fee THEN null`() = runTest {
            // Arrange
            coEvery {
                minAmount(userWalletId, loadedStatus, any<BigDecimal>())
            } returns IllegalStateException("no rate").left()

            // Act
            val actual = minDeposit.of(userWalletId, currency, legacyFee)

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN no currency status WHEN of with fee THEN null`() = runTest {
            // Arrange
            stubStatus(accountStatusList, none())

            // Act
            val actual = minDeposit.of(userWalletId, currency, legacyFee)

            // Assert
            assertThat(actual).isNull()
            coVerify(exactly = 0) { minAmount(any(), any(), any<BigDecimal>()) }
        }

        @Test
        fun `GIVEN fee paid in a token WHEN of with fee THEN null and status not read`() = runTest {
            // Arrange
            val tokenFee = Fee.Ethereum.TokenCurrency(
                amount = Amount(currencySymbol = "USDC", value = BigDecimal("1"), decimals = 6),
                gasLimit = BigInteger.valueOf(240_000),
                coinPriceInToken = BigInteger.ONE,
                feeTransferGasLimit = BigInteger.ONE,
                baseGas = BigInteger.ONE,
            )

            // Act
            val actual = minDeposit.of(userWalletId, currency, tokenFee)

            // Assert
            assertThat(actual).isNull()
            verify(exactly = 0) { supplier(userWalletId) }
            coVerify(exactly = 0) { minAmount(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            // 350_000 gas * 4 gwei
            FeeModel(name = "legacy fee", fee = legacyFee, nativeFee = BigDecimal("0.0014")),
            // 350_000 gas * 10 gwei
            FeeModel(name = "EIP-1559 fee priced at max fee", fee = eip1559Fee, nativeFee = BigDecimal("0.0035")),
            // 0.001 ETH over 240_000 gas, as the transaction builder derives a zero gas price
            FeeModel(
                name = "legacy fee without a gas price",
                fee = legacyFee.copy(gasPrice = BigInteger.ZERO),
                nativeFee = BigDecimal("0.0014583333331"),
            ),
        )
    }

    data class FeeModel(val name: String, val fee: Fee.Ethereum, val nativeFee: BigDecimal) {
        override fun toString(): String = name
    }

    private val legacyFee = Fee.Ethereum.Legacy(
        amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18),
        gasLimit = BigInteger.valueOf(240_000),
        gasPrice = BigInteger.valueOf(4_000_000_000),
    )

    private val eip1559Fee = Fee.Ethereum.EIP1559(
        amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18),
        gasLimit = BigInteger.valueOf(240_000),
        maxFeePerGas = BigInteger.valueOf(10_000_000_000),
        priorityFee = BigInteger.valueOf(1_000_000_000),
    )

    private fun stubStatus(list: AccountStatusList, result: Option<CryptoCurrencyStatus>) {
        every {
            with(CryptoCurrencyStatusOperations) { list.getCryptoCurrencyStatus(any<CryptoCurrency>()) }
        } returns result
    }
}