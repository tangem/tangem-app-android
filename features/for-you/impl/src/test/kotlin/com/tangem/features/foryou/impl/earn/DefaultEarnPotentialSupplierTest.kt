package com.tangem.features.foryou.impl.earn

import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.common.wallets.UserWalletsListRepository
import app.cash.turbine.test
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.usecase.StakingAvailabilityListUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyApyFlowUseCase
import com.tangem.features.earn.api.overview.EarnOverviewSupplier
import com.tangem.features.earn.api.overview.EarnOverviews
import com.tangem.features.foryou.EarnPotential
import com.tangem.features.foryou.impl.createLoadedValue
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.createEarnCurrency
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.createEarnOverviews
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.createStatus
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class DefaultEarnPotentialSupplierTest {

    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val multiAccountStatusListSupplier: MultiAccountStatusListSupplier = mockk()
    private val stakingAvailabilityListUseCase: StakingAvailabilityListUseCase = mockk()
    private val yieldSupplyApyFlowUseCase: YieldSupplyApyFlowUseCase = mockk()
    private val earnOverviewSupplier: EarnOverviewSupplier = mockk()

    private val supplier = DefaultEarnPotentialSupplier(
        userWalletsListRepository = userWalletsListRepository,
        multiAccountStatusListSupplier = multiAccountStatusListSupplier,
        stakingAvailabilityListUseCase = stakingAvailabilityListUseCase,
        yieldSupplyApyFlowUseCase = yieldSupplyApyFlowUseCase,
        earnOverviewSupplier = earnOverviewSupplier,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    private val unlockedWalletId = UserWalletId("aa")
    private val lockedWalletId = UserWalletId("bb")

    @BeforeEach
    fun setUp() {
        clearMocks(
            userWalletsListRepository,
            multiAccountStatusListSupplier,
            stakingAvailabilityListUseCase,
            yieldSupplyApyFlowUseCase,
            earnOverviewSupplier,
        )
        every { yieldSupplyApyFlowUseCase() } returns flowOf(emptyMap())
        coEvery { stakingAvailabilityListUseCase.invokeSync(any(), any()) } returns emptyMap()
    }

    @Test
    fun `GIVEN holdings with an Earn product WHEN supplied THEN the rate yields the yearly rewards`() = runTest {
        // Arrange
        val currency = createEarnCurrency()
        stubWallets(
            wallets = listOf(unlockedWallet()),
            statuses = mapOf(unlockedWalletId to createStatus(currency, createLoadedValue(fiatAmount = BigDecimal(200)))),
        )
        every { earnOverviewSupplier(unlockedWalletId) } returns flowOf(
            createEarnOverviews(currency = currency, rate = BigDecimal("0.05")),
        )

        // Act
        val actual = supplier().first()

        // Assert
        assertThat(actual).isEqualTo(EarnPotential.Available(yearlyRewards = BigDecimal("10.00"), isEarning = false))
    }

    @Test
    fun `GIVEN the only holding sits in a locked wallet WHEN supplied THEN there is nothing to earn on`() = runTest {
        // Arrange
        val currency = createEarnCurrency()
        stubWallets(
            wallets = listOf(unlockedWallet(), lockedWallet()),
            statuses = mapOf(lockedWalletId to createStatus(currency, createLoadedValue(fiatAmount = BigDecimal(200)))),
        )
        every { earnOverviewSupplier(any()) } returns flowOf(createEarnOverviews(currency = currency))

        // Act
        val actual = supplier().first()

        // Assert
        assertThat(actual).isEqualTo(EarnPotential.Nothing)
    }

    @Test
    fun `GIVEN every holding already earns WHEN supplied THEN all is earning`() = runTest {
        // Arrange — the product position sits outside the amount, so nothing is left idle
        val currency = createEarnCurrency()
        stubWallets(
            wallets = listOf(unlockedWallet()),
            statuses = mapOf(unlockedWalletId to createStatus(currency, placedValue())),
        )
        every { earnOverviewSupplier(unlockedWalletId) } returns flowOf(
            createEarnOverviews(currency = currency, isActive = true),
        )

        // Act
        val actual = supplier().first()

        // Assert
        assertThat(actual).isEqualTo(EarnPotential.AllEarning)
    }

    @Test
    fun `GIVEN a balance still loading WHEN it arrives THEN only the settled potential is emitted`() = runTest {
        // Arrange
        val currency = createEarnCurrency()
        val stake = createStatus(
            currency = createEarnCurrency(currencyId = "coin-sol", tokenId = "solana"),
            value = createLoadedValue(amount = BigDecimal.ZERO, fiatAmount = BigDecimal.ZERO),
        )
        val pendingBalance = MutableStateFlow(createStatus(currency, CryptoCurrencyStatus.Loading))
        stubWallets(wallets = listOf(unlockedWallet()), statuses = emptyMap())
        every { multiAccountStatusListSupplier.invokeAsMap() } returns pendingBalance.map { status ->
            linkedMapOf(
                unlockedWalletId to mockk<AccountStatusList> {
                    every { flattenPersonalCurrencies() } returns listOf(stake, status)
                },
            )
        }
        every { earnOverviewSupplier(unlockedWalletId) } returns flowOf(
            EarnOverviews(
                byCurrency = createEarnOverviews(currency = stake.currency, isActive = true).byCurrency +
                    createEarnOverviews(currency = currency, rate = BigDecimal("0.05")).byCurrency,
                source = StatusSource.ACTUAL,
            ),
        )

        supplier().test {
            // Act
            pendingBalance.value = createStatus(currency, createLoadedValue(fiatAmount = BigDecimal(200)))

            // Assert
            assertThat(awaitItem()).isEqualTo(
                EarnPotential.Available(yearlyRewards = BigDecimal("10.00"), isEarning = true),
            )
            expectNoEvents()
        }
    }

    @Test
    fun `GIVEN a cached balance WHEN it refreshes THEN only the settled potential is emitted`() = runTest {
        // Arrange
        val currency = createEarnCurrency()
        val stake = createStatus(
            currency = createEarnCurrency(currencyId = "coin-sol", tokenId = "solana"),
            value = createLoadedValue(amount = BigDecimal.ZERO, fiatAmount = BigDecimal.ZERO),
        )
        val pendingBalance = MutableStateFlow(
            // Cached before the user had funds to put to work: read alone, everything would already earn
            createStatus(
                currency = currency,
                value = createLoadedValue(
                    amount = BigDecimal.ZERO,
                    fiatAmount = BigDecimal.ZERO,
                    source = StatusSource.CACHE,
                ),
            ),
        )
        stubWallets(wallets = listOf(unlockedWallet()), statuses = emptyMap())
        every { multiAccountStatusListSupplier.invokeAsMap() } returns pendingBalance.map { status ->
            linkedMapOf(
                unlockedWalletId to mockk<AccountStatusList> {
                    every { flattenPersonalCurrencies() } returns listOf(stake, status)
                },
            )
        }
        every { earnOverviewSupplier(unlockedWalletId) } returns flowOf(
            EarnOverviews(
                byCurrency = createEarnOverviews(currency = stake.currency, isActive = true).byCurrency +
                    createEarnOverviews(currency = currency, rate = BigDecimal("0.05")).byCurrency,
                source = StatusSource.ACTUAL,
            ),
        )

        supplier().test {
            // Act
            pendingBalance.value = createStatus(currency, createLoadedValue(fiatAmount = BigDecimal(200)))

            // Assert
            assertThat(awaitItem()).isEqualTo(
                EarnPotential.Available(yearlyRewards = BigDecimal("10.00"), isEarning = true),
            )
            expectNoEvents()
        }
    }

    @Test
    fun `GIVEN Earn products still answering WHEN they settle THEN only the settled potential is emitted`() = runTest {
        // Arrange
        val currency = createEarnCurrency()
        val overviews = MutableStateFlow(createEarnOverviews(currency = currency).copy(source = StatusSource.CACHE))
        stubWallets(
            wallets = listOf(unlockedWallet()),
            statuses = mapOf(unlockedWalletId to createStatus(currency, placedValue())),
        )
        every { earnOverviewSupplier(unlockedWalletId) } returns overviews

        supplier().test {
            // Act
            overviews.value = createEarnOverviews(currency = currency, isActive = true)

            // Assert
            assertThat(awaitItem()).isEqualTo(EarnPotential.AllEarning)
            expectNoEvents()
        }
    }

    private fun stubWallets(wallets: List<UserWallet>, statuses: Map<UserWalletId, CryptoCurrencyStatus>) {
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(wallets)
        val accountsByWallet = wallets.associateTo(linkedMapOf()) { wallet ->
            wallet.walletId to mockk<AccountStatusList> {
                every { flattenPersonalCurrencies() } returns listOfNotNull(statuses[wallet.walletId])
            }
        }
        every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(accountsByWallet)
        every { earnOverviewSupplier(any()) } returns flowOf(EarnOverviews.Empty)
    }

    private fun placedValue() = createLoadedValue(amount = BigDecimal.ZERO, fiatAmount = BigDecimal.ZERO)

    private fun unlockedWallet(): UserWallet = MockUserWalletFactory.create().copy(walletId = unlockedWalletId)

    /** `UserWallet.Cold.isLocked` is `scanResponse.card.wallets.isEmpty()`. */
    private fun lockedWallet(): UserWallet = MockUserWalletFactory.create().copy(walletId = lockedWalletId).let {
        it.copy(scanResponse = it.scanResponse.copy(card = it.scanResponse.card.copy(wallets = emptyList())))
    }
}