package com.tangem.features.earn.vault.impl.product

import arrow.core.Option
import arrow.core.left
import arrow.core.none
import arrow.core.right
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.yield.supply.usecase.YieldSupplyMinAmountUseCase
import com.tangem.utils.logging.TangemLogger
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultMinDepositTest {

    private val minAmount: YieldSupplyMinAmountUseCase = mockk()
    private val supplier: SingleAccountStatusListSupplier = mockk()
    private val accountStatusList: AccountStatusList = mockk()
    private val loadedStatus: CryptoCurrencyStatus = mockk()
    private val userWalletId = MockUserWalletFactory.create().walletId
    private val currency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)

    private val minDeposit = VaultMinDeposit(minAmount, supplier)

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
        clearMocks(minAmount, supplier, accountStatusList, loadedStatus)
        clearMocks(TangemLogger, answers = false)
        every { loadedStatus.value } returns mockk<CryptoCurrencyStatus.Loaded>()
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

    private fun stubStatus(list: AccountStatusList, result: Option<CryptoCurrencyStatus>) {
        every {
            with(CryptoCurrencyStatusOperations) { list.getCryptoCurrencyStatus(any<CryptoCurrency>()) }
        } returns result
    }
}