package com.tangem.features.earn.staking.impl

import app.cash.turbine.Event
import app.cash.turbine.test
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.res.R as ResR
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.ImageReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.JointAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.StakingIdFactory
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.model.StakingBalance
import com.tangem.domain.staking.model.StakingID
import com.tangem.domain.staking.model.StakingIntegrationID
import com.tangem.domain.staking.model.StakingOption
import com.tangem.domain.staking.model.stakekit.StakingError
import com.tangem.domain.staking.repositories.P2PEthPoolRepository
import com.tangem.domain.staking.repositories.StakingRepository
import com.tangem.domain.staking.multi.MultiStakingBalanceProducer
import com.tangem.domain.staking.multi.MultiStakingBalanceSupplier
import com.tangem.domain.staking.single.SingleStakingBalanceFetcher
import com.tangem.features.earn.api.overview.EarnBadgeAccent
import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics
import com.tangem.features.earn.product.api.navigation.EarnNavigator
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.product.api.product.EarnPositionState
import com.tangem.features.earn.product.api.product.EarnPositionSummary
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProductSummary
import com.tangem.features.earn.product.api.product.EarnProvider
import com.tangem.features.earn.product.api.product.EarnSummaries
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.staking.impl.fixtures.coin
import com.tangem.features.earn.staking.impl.fixtures.currencyStatus
import com.tangem.features.earn.staking.impl.fixtures.polygonToken
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.staking.MockStaking
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class PooledStakingEarnProductTest {

    private val accountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val stakingRepository: StakingRepository = mockk()
    private val p2pEthPoolRepository: P2PEthPoolRepository = mockk()
    private val stakingIdFactory: StakingIdFactory = mockk()
    private val singleStakingBalanceFetcher: SingleStakingBalanceFetcher = mockk()
    private val multiStakingBalanceSupplier: MultiStakingBalanceSupplier = mockk()

    private val product = PooledStakingEarnProduct(
        accountStatusListSupplier = accountStatusListSupplier,
        stakingRepository = stakingRepository,
        p2pEthPoolRepository = p2pEthPoolRepository,
        stakingIdFactory = stakingIdFactory,
        singleStakingBalanceFetcher = singleStakingBalanceFetcher,
        multiStakingBalanceSupplier = multiStakingBalanceSupplier,
        mapper = PooledStakingMapper(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            accountStatusListSupplier,
            stakingRepository,
            p2pEthPoolRepository,
            stakingIdFactory,
            singleStakingBalanceFetcher,
            multiStakingBalanceSupplier,
        )
        every { multiStakingBalanceSupplier(any()) } returns flowOf(emptySet())
        every { stakingIdFactory.create(currencyId = any(), defaultAddress = any()) } returns
            StakingIdFactory.Error.UnsupportedCurrency.left()
    }

    private val userWalletId = UserWalletId("1234567890ABCDEF")
    private val ethereum = coin(Blockchain.Ethereum)
    private val secondEthereum = secondAccountOf(ethereum)
    private val available = StakingAvailability.Available(
        StakingOption.P2PEthPool(vaults = listOf(MockStaking.vault())),
    )

    @Test
    fun `GIVEN product WHEN reading metadata THEN identity, title, provider and legacy block flag of pooled staking`() {
        // Assert
        assertThat(product.id).isEqualTo(EarnProductId("staking"))
        assertThat(product.rank).isEqualTo(1)
        assertThat(product.title).isEqualTo(resourceReference(ResR.string.earn_product_pooled_staking))
        assertThat(product.provider).isEqualTo(
            EarnProvider(title = stringReference("P2P.org"), icon = ImageReference.Res(R.drawable.ic_p2p_logo)),
        )
        assertThat(product.analytics).isEqualTo(EarnProductAnalytics(category = "ETH Staking", product = "Staking"))
    }

    @Test
    fun `GIVEN product WHEN reading the badge accent THEN Info`() {
        // Assert
        assertThat(product.badgeAccent).isEqualTo(EarnBadgeAccent.Info)
    }

    @Test
    fun `GIVEN two ETH coins and a Solana coin and a token WHEN summaries THEN entries only for the two ETH coins`() =
        runTest {
            // Arrange
            val solana = currencyStatus(currency = coin(Blockchain.Solana))
            val token = currencyStatus(currency = polygonToken())
            val staked = status(ethereum, MockStaking.p2pBalance(accounts = listOf(MockStaking.p2pAccount())))
            val unstaked = status(secondEthereum)
            every { accountStatusListSupplier(userWalletId) } returns flowOf(accountList(staked, unstaked, solana, token))
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, secondEthereum) } returns flowOf(available)

            // Act
            val actual = settledSummaries().first()

            // Assert
            assertThat(actual.keys).containsExactly(ethereum.id, secondEthereum.id)
            assertThat(actual.getValue(ethereum.id).position).isEqualTo(EarnPositionSummary(BigDecimal.ONE))
            assertThat(actual.getValue(secondEthereum.id).position).isNull()
            assertThat(actual.getValue(secondEthereum.id).route).isEqualTo(stakingRoute(userWalletId, secondEthereum))
            verify(exactly = 0) { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, solana.currency) }
            verify(exactly = 0) { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, token.currency) }
        }

    @Test
    fun `GIVEN no pool currency WHEN summaries THEN empty map`() = runTest {
        // Arrange
        every { accountStatusListSupplier(userWalletId) } returns
            flowOf(accountList(currencyStatus(currency = coin(Blockchain.Solana))))

        // Act
        val actual = product.summaries(userWalletId).first().byCurrency

        // Assert
        assertThat(actual).isEmpty()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadingCurrencies {

        @Test
        fun `GIVEN a pool currency still Loading WHEN summaries THEN it is loading until its status loads`() =
            runTest {
                // Arrange
                val ticks = MutableSharedFlow<AccountStatusList>(replay = 1)
                ticks.tryEmit(accountList(loadingStatus(ethereum)))
                every { accountStatusListSupplier(userWalletId) } returns ticks
                every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)

                // Act & Assert
                product.summaries(userWalletId).test {
                    assertThat(awaitItem())
                        .isEqualTo(EarnSummaries(byCurrency = emptyMap(), loadingCurrencies = setOf(ethereum.id)))
                    ticks.emit(accountList(status(ethereum)))
                    assertThat(awaitItem())
                        .isEqualTo(EarnSummaries(mapOf(ethereum.id to listOf(summaryOf(ethereum)))))
                    cancelAndIgnoreRemainingEvents()
                }
            }

        @Test
        fun `GIVEN one ETH account loaded and another Loading WHEN summaries THEN the loaded one is published`() =
            runTest {
                // Arrange
                every { accountStatusListSupplier(userWalletId) } returns
                    flowOf(accountList(status(ethereum), loadingStatus(secondEthereum)))
                every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)
                every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, secondEthereum) } returns flowOf(available)

                // Act
                val actual = latestAnswer()

                // Assert
                val expected = EarnSummaries(
                    byCurrency = mapOf(ethereum.id to listOf(summaryOf(ethereum))),
                    loadingCurrencies = setOf(secondEthereum.id),
                )
                assertThat(actual).isEqualTo(expected)
            }

        @Test
        fun `GIVEN two ETH accounts and one availability still silent WHEN summaries THEN the other one is published`() =
            runTest {
                // Arrange
                every { accountStatusListSupplier(userWalletId) } returns
                    flowOf(accountList(status(ethereum), status(secondEthereum)))
                every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)
                every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, secondEthereum) } returns MutableSharedFlow()

                // Act
                val actual = latestAnswer()

                // Assert
                val expected = EarnSummaries(
                    byCurrency = mapOf(ethereum.id to listOf(summaryOf(ethereum))),
                    loadingCurrencies = setOf(secondEthereum.id),
                )
                assertThat(actual).isEqualTo(expected)
            }

        @Test
        fun `GIVEN a new pool currency without availability yet WHEN summaries THEN it is loading`() = runTest {
            // Arrange
            val ticks = MutableSharedFlow<AccountStatusList>(replay = 1)
            ticks.tryEmit(accountList(status(ethereum)))
            every { accountStatusListSupplier(userWalletId) } returns ticks
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, secondEthereum) } returns MutableSharedFlow()

            // Act & Assert
            product.summaries(userWalletId).test {
                ticks.emit(accountList(status(ethereum), status(secondEthereum)))
                val expected = EarnSummaries(
                    byCurrency = mapOf(ethereum.id to listOf(summaryOf(ethereum))),
                    loadingCurrencies = setOf(secondEthereum.id),
                )
                assertThat(expectMostRecentItem()).isEqualTo(expected)
                cancelAndIgnoreRemainingEvents()
            }
        }

        @Test
        fun `GIVEN a joint account with ETH still loading WHEN summaries THEN its ETH is loading`() = runTest {
            // Arrange
            val joint: AccountStatus.Joint = mockk {
                every { value } returns JointAccountStatusValue.Loading
                every { account.cryptoCurrencies } returns listOf(secondEthereum, polygonToken())
            }
            every { accountStatusListSupplier(userWalletId) } returns
                flowOf(accountList(status(ethereum), accountStatuses = listOf(joint)))
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)

            // Act
            val actual = latestAnswer()

            // Assert
            val expected = EarnSummaries(
                byCurrency = mapOf(ethereum.id to listOf(summaryOf(ethereum))),
                loadingCurrencies = setOf(secondEthereum.id),
            )
            assertThat(actual).isEqualTo(expected)
        }

        @Test
        fun `GIVEN the pool currency set changes WHEN the restarted availabilities are silent THEN ETH keeps its summary`() =
            runTest {
                // Arrange
                val ticks = MutableSharedFlow<AccountStatusList>(replay = 1)
                ticks.tryEmit(accountList(status(ethereum)))
                every { accountStatusListSupplier(userWalletId) } returns ticks
                var ethSubscriptions = 0
                every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flow {
                    if (ethSubscriptions++ > 0) awaitCancellation()
                    emit(available)
                }
                every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, secondEthereum) } returns MutableSharedFlow()

                // Act & Assert
                product.summaries(userWalletId).test {
                    expectMostRecentItem()
                    ticks.emit(accountList(status(ethereum), status(secondEthereum)))
                    val afterChange = cancelAndConsumeRemainingEvents()
                        .filterIsInstance<Event.Item<EarnSummaries>>()
                        .map { it.value }
                    val expected = EarnSummaries(
                        byCurrency = mapOf(ethereum.id to listOf(summaryOf(ethereum))),
                        loadingCurrencies = setOf(secondEthereum.id),
                    )
                    assertThat(afterChange).containsExactly(expected)
                }
            }

        private suspend fun latestAnswer(): EarnSummaries {
            var latest: EarnSummaries? = null
            product.summaries(userWalletId).test {
                latest = expectMostRecentItem()
                cancelAndIgnoreRemainingEvents()
            }
            return requireNotNull(latest)
        }

        private fun loadingStatus(currency: CryptoCurrency): CryptoCurrencyStatus =
            CryptoCurrencyStatus(currency = currency, value = CryptoCurrencyStatus.Loading)

        private fun summaryOf(currency: CryptoCurrency): EarnProductSummary = requireNotNull(
            PooledStakingMapper().summary(userWalletId = userWalletId, status = status(currency), availability = available),
        )
    }

    @Test
    fun `GIVEN availability flips from Available to TemporaryUnavailable WHEN summaries THEN second map is empty`() =
        runTest {
            // Arrange
            val availability = MutableSharedFlow<StakingAvailability>(replay = 1)
            availability.tryEmit(available)
            every { accountStatusListSupplier(userWalletId) } returns flowOf(accountList(status(ethereum)))
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns availability

            // Act & Assert
            settledSummaries().test {
                assertThat(awaitItem().keys).containsExactly(ethereum.id)
                availability.emit(StakingAvailability.TemporaryUnavailable)
                assertThat(awaitItem()).isEmpty()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `GIVEN a status tick without new currencies WHEN summaries THEN availability is kept and position updates`() =
        runTest {
            // Arrange
            val ticks = MutableSharedFlow<AccountStatusList>(replay = 1)
            ticks.tryEmit(accountList(status(ethereum)))
            every { accountStatusListSupplier(userWalletId) } returns ticks
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)
            val staked = status(ethereum, MockStaking.p2pBalance(accounts = listOf(MockStaking.p2pAccount())))

            // Act & Assert
            settledSummaries().test {
                assertThat(awaitItem().getValue(ethereum.id).position).isNull()
                ticks.emit(accountList(staked))
                assertThat(awaitItem().getValue(ethereum.id).position).isEqualTo(EarnPositionSummary(BigDecimal.ONE))
                verify(exactly = 1) { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) }
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `GIVEN availability WHEN state THEN Loading first then Ready and Unavailable after the flip`() = runTest {
        // Arrange
        val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)
        val availability = MutableSharedFlow<StakingAvailability>(replay = 1)
        every { accountStatusListSupplier(userWalletId) } returns flowOf(accountList(status(ethereum)))
        every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns availability

        // Act & Assert
        product.state(params).test {
            assertThat(awaitItem()).isEqualTo(EarnProductState.Loading)
            availability.emit(available)
            assertThat(awaitItem()).isInstanceOf(EarnProductState.Ready::class.java)
            availability.emit(StakingAvailability.TemporaryUnavailable)
            assertThat(awaitItem()).isEqualTo(EarnProductState.Unavailable)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `GIVEN currency not in the account list WHEN state THEN Loading then Unavailable`() = runTest {
        // Arrange
        val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)
        every { accountStatusListSupplier(userWalletId) } returns
            flowOf(accountList(currencyStatus(currency = coin(Blockchain.Solana))))
        every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)

        // Act & Assert
        product.state(params).test {
            assertThat(awaitItem()).isEqualTo(EarnProductState.Loading)
            assertThat(awaitItem()).isEqualTo(EarnProductState.Unavailable)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `GIVEN currency removed from the account list WHEN state THEN Ready then Unavailable`() = runTest {
        // Arrange
        val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)
        val accountLists = MutableSharedFlow<AccountStatusList>(replay = 1)
        accountLists.tryEmit(accountList(status(ethereum)))
        every { accountStatusListSupplier(userWalletId) } returns accountLists
        every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)

        // Act & Assert
        product.state(params).test {
            assertThat(awaitItem()).isEqualTo(EarnProductState.Loading)
            assertThat(awaitItem()).isInstanceOf(EarnProductState.Ready::class.java)
            accountLists.emit(accountList())
            assertThat(awaitItem()).isEqualTo(EarnProductState.Unavailable)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `GIVEN any action WHEN actionHandler onActionClick THEN navigator gets exactly FeatureEntry Staking`() = runTest {
        // Arrange
        val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)
        every { accountStatusListSupplier(userWalletId) } returns flowOf(accountList(status(ethereum)))
        every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)
        val summary = settledSummaries().first().getValue(ethereum.id)
        val ready = product.state(params).first { it is EarnProductState.Ready } as EarnProductState.Ready
        val navigator: EarnNavigator = mockk(relaxed = true)
        val expectedRoute = stakingRoute(userWalletId, ethereum)

        // Act
        val handler = product.actionHandler(params, navigator)
        handler.onActionClick(summary.onClickAction)
        handler.onActionClick(ready.primary.action)
        handler.onActionClick(Deposit())

        // Assert
        assertThat(summary.route).isEqualTo(expectedRoute)
        verify(exactly = 3) { navigator.navigate(expectedRoute) }
        confirmVerified(navigator)
    }

    @Test
    fun `GIVEN two handlers with different navigators WHEN each is clicked THEN only its own navigator is called`() {
        // Arrange
        val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)
        val first: EarnNavigator = mockk(relaxed = true)
        val second: EarnNavigator = mockk(relaxed = true)
        val action = PooledStakingAction(resourceReference(ResR.string.eth_yield_manage))
        val firstHandler = product.actionHandler(params, first)
        val secondHandler = product.actionHandler(params, second)

        // Act
        firstHandler.onActionClick(action)

        // Assert
        verify(exactly = 1) { first.navigate(any()) }
        verify(exactly = 0) { second.navigate(any()) }

        // Act
        secondHandler.onActionClick(action)

        // Assert
        verify(exactly = 1) { first.navigate(any()) }
        verify(exactly = 1) { second.navigate(any()) }
    }

    @Test
    fun `GIVEN any period WHEN apyHistory THEN Right with empty history`() = runTest {
        // Act
        val actual = product.apyHistory(
            params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID),
            period = EarnPeriod(id = "1m", label = stringReference("1M")),
        )

        // Assert
        assertThat(actual).isEqualTo(EarnApyHistory(points = emptyList(), average = null).right())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Refresh {

        private val stakingId = StakingID(integrationId = MockStaking.P2P_ID, address = MockStaking.DELEGATOR_ADDRESS)
        private val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failing step WHEN refresh THEN Left`(model: RefreshModel) = runTest {
            // Arrange
            arrange(model)

            // Act
            val actual = product.refresh(params)

            // Assert
            assertThat(actual.isLeft()).isTrue()
        }

        @Test
        fun `GIVEN all steps succeed WHEN refresh THEN Right and the fetcher got the StakingID of the wallet`() =
            runTest {
                // Arrange
                arrange(RefreshModel(name = "success"))

                // Act
                val actual = product.refresh(params)

                // Assert
                assertThat(actual).isEqualTo(Unit.right())
                coVerify(exactly = 1) {
                    singleStakingBalanceFetcher(SingleStakingBalanceFetcher.Params(userWalletId, stakingId))
                }
            }

        @Test
        fun `GIVEN fetchVaults throws CancellationException WHEN refresh THEN the exception is rethrown`() = runTest {
            // Arrange
            arrange(RefreshModel(name = "cancelled", vaultsFailure = CancellationException("cancelled")))

            // Act
            val thrown = runCatching { product.refresh(params) }.exceptionOrNull()

            // Assert
            assertThat(thrown).isInstanceOf(CancellationException::class.java)
        }

        private fun arrange(model: RefreshModel) {
            coEvery { p2pEthPoolRepository.fetchVaults(any()) } answers {
                model.vaultsFailure?.let { throw it }
                model.vaultsError?.left() ?: Unit.right()
            }
            coEvery { p2pEthPoolRepository.fetchVaultLimits() } answers {
                model.limitsFailure?.let { throw it }
                model.limitsError?.left() ?: Unit.right()
            }
            coEvery { stakingIdFactory.create(userWalletId, ethereum) } returns
                (model.idFailure?.left() ?: stakingId.right())
            coEvery { singleStakingBalanceFetcher(any()) } returns
                (model.fetcherFailure?.left() ?: Unit.right())
        }

        @Test
        fun `GIVEN an unsupported staking id WHEN refresh THEN Right and the balance is not fetched`() = runTest {
            // Arrange
            arrange(RefreshModel(name = "unsupported", idFailure = StakingIdFactory.Error.UnsupportedCurrency))

            // Act
            val actual = product.refresh(params)

            // Assert
            assertThat(actual).isEqualTo(Unit.right())
            coVerify(exactly = 0) { singleStakingBalanceFetcher(any()) }
        }

        private fun provideTestModels() = listOf(
            RefreshModel(name = "fetchVaults throws", vaultsFailure = IllegalStateException("vaults")),
            RefreshModel(name = "fetchVaultLimits throws", limitsFailure = IllegalStateException("limits")),
            RefreshModel(name = "vaults request fails", vaultsError = StakingError.DomainError("vaults")),
            RefreshModel(name = "limits request fails", limitsError = StakingError.DomainError("limits")),
            RefreshModel(
                name = "no address",
                idFailure = StakingIdFactory.Error.UnableToGetAddress(StakingIntegrationID.P2PEthPool),
            ),
            RefreshModel(name = "balance fetcher fails", fetcherFailure = IllegalStateException("balance")),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RefreshOfOtherCurrencies {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a currency that is not a pool currency WHEN refresh THEN Right and nothing is fetched`(
            model: CurrencyModel,
        ) = runTest {
            // Act
            val actual = product.refresh(EarnProduct.Params(userWalletId, model.currency, STAKING_ID))

            // Assert
            assertThat(actual).isEqualTo(Unit.right())
            coVerify(exactly = 0) { p2pEthPoolRepository.fetchVaults(any()) }
            coVerify(exactly = 0) { p2pEthPoolRepository.fetchVaultLimits() }
            coVerify(exactly = 0) { stakingIdFactory.create(any<UserWalletId>(), any<CryptoCurrency>()) }
            coVerify(exactly = 0) { singleStakingBalanceFetcher(any()) }
        }

        private fun provideTestModels() = listOf(
            CurrencyModel(name = "Bitcoin coin", currency = coin(Blockchain.Bitcoin)),
            CurrencyModel(name = "Solana coin", currency = coin(Blockchain.Solana)),
            CurrencyModel(name = "Ethereum token", currency = polygonToken()),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BalanceFailure {

        private val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)
        private val poolStakingId = StakingID(integrationId = MockStaking.P2P_ID, address = STATUS_ADDRESS)
        private val failure = StakingBalance.Error(poolStakingId)
        private val manage = PooledStakingAction(resourceReference(ResR.string.eth_yield_manage))
        private val startEarning = PooledStakingAction(resourceReference(ResR.string.eth_yield_start_earning))

        @BeforeEach
        fun arrangeCurrency() {
            every { accountStatusListSupplier(userWalletId) } returns flowOf(accountList(status(ethereum)))
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns flowOf(available)
            every { stakingIdFactory.create(currencyId = ethereum.id, defaultAddress = STATUS_ADDRESS) } returns
                poolStakingId.right()
        }

        @Test
        fun `GIVEN the balance of the currency failed WHEN state THEN Unknown position and Manage`() = runTest {
            // Arrange
            arrangeBalances(flowOf(setOf(failure)))

            // Act
            val actual = product.state(params).first { it is EarnProductState.Ready } as EarnProductState.Ready

            // Assert
            assertThat(actual.position).isEqualTo(EarnPositionState.Unknown)
            assertThat(actual.primary.action).isEqualTo(manage)
        }

        @Test
        fun `GIVEN the balance of the currency failed WHEN summaries THEN no position and Manage`() = runTest {
            // Arrange
            arrangeBalances(flowOf(setOf(failure)))

            // Act
            val actual = settledSummaries().first().getValue(ethereum.id)

            // Assert
            assertThat(actual.position).isNull()
            assertThat(actual.onClickAction).isEqualTo(manage)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an empty balance of the currency WHEN state THEN position and button follow its source`(
            model: EmptyBalanceModel,
        ) = runTest {
            // Arrange
            arrangeBalances(flowOf(setOf(StakingBalance.Empty(poolStakingId, model.source))))

            // Act
            val actual = product.state(params).first { it is EarnProductState.Ready } as EarnProductState.Ready

            // Assert
            assertThat(actual.position).isEqualTo(model.position)
            assertThat(actual.primary.action).isEqualTo(model.action)
        }

        @Test
        fun `GIVEN a refresh failed over an empty balance WHEN summaries THEN no position and Manage`() = runTest {
            // Arrange
            arrangeBalances(flowOf(setOf(StakingBalance.Empty(poolStakingId, StatusSource.ONLY_CACHE))))

            // Act
            val actual = settledSummaries().first().getValue(ethereum.id)

            // Assert
            assertThat(actual.position).isNull()
            assertThat(actual.onClickAction).isEqualTo(manage)
        }

        @Test
        fun `GIVEN the balance of another address failed WHEN state THEN position is None`() = runTest {
            // Arrange
            val other = StakingBalance.Error(StakingID(integrationId = MockStaking.P2P_ID, address = "other"))
            arrangeBalances(flowOf(setOf(other, StakingBalance.Empty(poolStakingId, StatusSource.ACTUAL))))

            // Act
            val actual = product.state(params).first { it is EarnProductState.Ready } as EarnProductState.Ready

            // Assert
            assertThat(actual.position).isEqualTo(EarnPositionState.None)
            assertThat(actual.primary.action).isEqualTo(startEarning)
        }

        @Test
        fun `GIVEN no failed balance WHEN state THEN position is None`() = runTest {
            // Arrange
            arrangeBalances(flowOf(setOf(StakingBalance.Empty(poolStakingId, StatusSource.ACTUAL))))

            // Act
            val actual = product.state(params).first { it is EarnProductState.Ready } as EarnProductState.Ready

            // Assert
            assertThat(actual.position).isEqualTo(EarnPositionState.None)
            assertThat(actual.primary.action).isEqualTo(startEarning)
        }

        @Test
        fun `GIVEN the staking id cannot be built WHEN state THEN position is None`() = runTest {
            // Arrange
            arrangeBalances(flowOf(setOf(failure)))
            every { stakingIdFactory.create(currencyId = ethereum.id, defaultAddress = STATUS_ADDRESS) } returns
                StakingIdFactory.Error.UnsupportedCurrency.left()

            // Act
            val actual = product.state(params).first { it is EarnProductState.Ready } as EarnProductState.Ready

            // Assert
            assertThat(actual.position).isEqualTo(EarnPositionState.None)
        }

        @Test
        fun `GIVEN the balances arrive after the statuses WHEN state THEN Loading until they do`() = runTest {
            // Arrange
            val balances = MutableSharedFlow<Set<StakingBalance>>(replay = 1)
            arrangeBalances(balances)

            // Act & Assert
            product.state(params).test {
                assertThat(awaitItem()).isEqualTo(EarnProductState.Loading)
                expectNoEvents()
                balances.emit(setOf(failure))
                assertThat((awaitItem() as EarnProductState.Ready).position).isEqualTo(EarnPositionState.Unknown)
                cancelAndIgnoreRemainingEvents()
            }
        }

        @Test
        fun `GIVEN a failed balance that a later fetch fixes WHEN state THEN Unknown then None`() = runTest {
            // Arrange
            val balances = MutableSharedFlow<Set<StakingBalance>>(replay = 1)
            balances.tryEmit(setOf(failure))
            arrangeBalances(balances)

            // Act & Assert
            product.state(params).test {
                assertThat(awaitItem()).isEqualTo(EarnProductState.Loading)
                assertThat((awaitItem() as EarnProductState.Ready).position).isEqualTo(EarnPositionState.Unknown)
                balances.emit(setOf(StakingBalance.Empty(poolStakingId, StatusSource.ACTUAL)))
                assertThat((awaitItem() as EarnProductState.Ready).position).isEqualTo(EarnPositionState.None)
                cancelAndIgnoreRemainingEvents()
            }
        }

        private fun arrangeBalances(balances: Flow<Set<StakingBalance>>) {
            every { multiStakingBalanceSupplier(MultiStakingBalanceProducer.Params(userWalletId)) } returns balances
        }

        private fun provideTestModels() = listOf(
            EmptyBalanceModel(StatusSource.ONLY_CACHE, EarnPositionState.Unknown, manage),
            EmptyBalanceModel(StatusSource.ACTUAL, EarnPositionState.None, startEarning),
            EmptyBalanceModel(StatusSource.CACHE, EarnPositionState.None, startEarning),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AvailabilityLoading {

        private val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)

        @Test
        fun `GIVEN the pool availability is still loading WHEN summaries THEN ETH is loading until it answers`() =
            runTest {
                // Arrange
                val availability = MutableSharedFlow<StakingAvailability?>(replay = 1)
                availability.tryEmit(null)
                every { accountStatusListSupplier(userWalletId) } returns flowOf(accountList(status(ethereum)))
                every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns availability

                // Act & Assert
                product.summaries(userWalletId).test {
                    assertThat(awaitItem())
                        .isEqualTo(EarnSummaries(byCurrency = emptyMap(), loadingCurrencies = setOf(ethereum.id)))
                    availability.emit(available)
                    assertThat(awaitItem().byCurrency.keys).containsExactly(ethereum.id)
                    cancelAndIgnoreRemainingEvents()
                }
            }

        @Test
        fun `GIVEN the pool answered TemporaryUnavailable WHEN summaries THEN settled without staking`() = runTest {
            // Arrange
            every { accountStatusListSupplier(userWalletId) } returns flowOf(accountList(status(ethereum)))
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns
                flowOf(StakingAvailability.TemporaryUnavailable)

            // Act
            val actual = latestSummaries()

            // Assert
            assertThat(actual).isEqualTo(EarnSummaries(byCurrency = emptyMap()))
        }

        @Test
        fun `GIVEN the pool availability is still loading WHEN state THEN Loading until it answers`() = runTest {
            // Arrange
            val availability = MutableSharedFlow<StakingAvailability?>(replay = 1)
            availability.tryEmit(null)
            every { accountStatusListSupplier(userWalletId) } returns flowOf(accountList(status(ethereum)))
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns availability

            // Act & Assert
            product.state(params).test {
                assertThat(awaitItem()).isEqualTo(EarnProductState.Loading)
                expectNoEvents()
                availability.emit(available)
                assertThat(awaitItem()).isInstanceOf(EarnProductState.Ready::class.java)
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FirstBalance {

        private val params = EarnProduct.Params(userWalletId, ethereum, STAKING_ID)
        private val poolStakingId = StakingID(integrationId = MockStaking.P2P_ID, address = STATUS_ADDRESS)
        private val stake = MockStaking.p2pBalance(address = STATUS_ADDRESS)
        private val noStake = StakingBalance.Empty(poolStakingId, StatusSource.ACTUAL)
        private val full = StakingAvailability.Full(StakingOption.P2PEthPool(vaults = listOf(MockStaking.vault())))

        @BeforeEach
        fun arrangeStakingId() {
            every { stakingIdFactory.create(currencyId = ethereum.id, defaultAddress = STATUS_ADDRESS) } returns
                poolStakingId.right()
        }

        @Test
        fun `GIVEN no balance of the currency yet WHEN summaries THEN loading until the first answer`() = runTest {
            // Arrange
            val balances = MutableSharedFlow<Set<StakingBalance>>(replay = 1)
            balances.tryEmit(emptySet())
            arrange(statuses = flowOf(accountList(status(ethereum))), availability = available, balances = balances)

            // Act & Assert
            product.summaries(userWalletId).test {
                assertThat(awaitItem())
                    .isEqualTo(EarnSummaries(byCurrency = emptyMap(), loadingCurrencies = setOf(ethereum.id)))
                balances.emit(setOf(noStake))
                val settled = awaitItem()
                assertThat(settled.loadingCurrencies).isEmpty()
                assertThat(settled.byCurrency.getValue(ethereum.id).single().position).isNull()
                cancelAndIgnoreRemainingEvents()
            }
        }

        @Test
        fun `GIVEN a full pool and no balance yet WHEN summaries THEN loading until the stake shows`() = runTest {
            // Arrange
            val statuses = MutableSharedFlow<AccountStatusList>(replay = 1)
            statuses.tryEmit(accountList(status(ethereum)))
            val balances = MutableSharedFlow<Set<StakingBalance>>(replay = 1)
            balances.tryEmit(emptySet())
            arrange(statuses = statuses, availability = full, balances = balances)

            // Act & Assert
            product.summaries(userWalletId).test {
                assertThat(awaitItem().loadingCurrencies).containsExactly(ethereum.id)
                balances.emit(setOf(stake))
                statuses.emit(accountList(status(ethereum, stake)))
                val settled = expectMostRecentItem()
                assertThat(settled.loadingCurrencies).isEmpty()
                assertThat(settled.byCurrency.getValue(ethereum.id).single().position)
                    .isEqualTo(EarnPositionSummary(BigDecimal.ONE))
                cancelAndIgnoreRemainingEvents()
            }
        }

        @Test
        fun `GIVEN the stored stake is not in the status yet WHEN summaries THEN still loading`() = runTest {
            // Arrange
            arrange(statuses = flowOf(accountList(status(ethereum))), availability = available, balances = flowOf(setOf(stake)))

            // Act
            val actual = latestSummaries()

            // Assert
            assertThat(actual).isEqualTo(EarnSummaries(byCurrency = emptyMap(), loadingCurrencies = setOf(ethereum.id)))
        }

        @Test
        fun `GIVEN no offer WHEN summaries THEN a missing balance is not awaited`() = runTest {
            // Arrange
            arrange(
                statuses = flowOf(accountList(status(ethereum))),
                availability = StakingAvailability.TemporaryUnavailable,
                balances = flowOf(emptySet()),
            )

            // Act
            val actual = latestSummaries()

            // Assert
            assertThat(actual).isEqualTo(EarnSummaries(byCurrency = emptyMap()))
        }

        @Test
        fun `GIVEN an unreachable network WHEN summaries THEN a stored stake is not awaited`() = runTest {
            // Arrange
            val unreachable = CryptoCurrencyStatus(
                currency = ethereum,
                value = CryptoCurrencyStatus.Unreachable(
                    priceChange = null,
                    fiatRate = null,
                    networkAddress = status(ethereum).value.networkAddress,
                ),
            )
            arrange(statuses = flowOf(accountList(unreachable)), availability = available, balances = flowOf(setOf(stake)))

            // Act
            val actual = latestSummaries()

            // Assert
            assertThat(actual).isEqualTo(EarnSummaries(byCurrency = emptyMap()))
        }

        @Test
        fun `GIVEN no balance of the currency yet WHEN state THEN Loading until the first answer`() = runTest {
            // Arrange
            val balances = MutableSharedFlow<Set<StakingBalance>>(replay = 1)
            balances.tryEmit(emptySet())
            arrange(statuses = flowOf(accountList(status(ethereum))), availability = available, balances = balances)

            // Act & Assert
            product.state(params).test {
                assertThat(awaitItem()).isEqualTo(EarnProductState.Loading)
                expectNoEvents()
                balances.emit(setOf(noStake))
                assertThat((awaitItem() as EarnProductState.Ready).position).isEqualTo(EarnPositionState.None)
                cancelAndIgnoreRemainingEvents()
            }
        }

        private fun arrange(
            statuses: Flow<AccountStatusList>,
            availability: StakingAvailability,
            balances: Flow<Set<StakingBalance>>,
        ) {
            every { accountStatusListSupplier(userWalletId) } returns statuses
            every { stakingRepository.getStakingAvailabilityOrLoading(userWalletId, ethereum) } returns
                flowOf(availability)
            every { multiStakingBalanceSupplier(MultiStakingBalanceProducer.Params(userWalletId)) } returns balances
        }
    }

    internal data class EmptyBalanceModel(
        val source: StatusSource,
        val position: EarnPositionState,
        val action: PooledStakingAction,
    )

    private fun status(currency: CryptoCurrency, position: StakingBalance? = null): CryptoCurrencyStatus =
        currencyStatus(currency = currency, stakingBalance = position)

    private suspend fun latestSummaries(): EarnSummaries {
        var latest: EarnSummaries? = null
        product.summaries(userWalletId).test {
            latest = expectMostRecentItem()
            cancelAndIgnoreRemainingEvents()
        }
        return requireNotNull(latest)
    }

    private fun settledSummaries(): Flow<Map<CryptoCurrency.ID, EarnProductSummary>> = product
        .summaries(userWalletId)
        .filter { it.loadingCurrencies.isEmpty() }
        .map { summaries -> summaries.byCurrency.mapValues { (_, offers) -> offers.single() } }

    private fun accountList(
        vararg statuses: CryptoCurrencyStatus,
        accountStatuses: List<AccountStatus> = emptyList(),
    ): AccountStatusList = mockk {
        every { flattenCurrencies() } returns statuses.toList()
        every { this@mockk.accountStatuses } returns accountStatuses
    }

    private fun secondAccountOf(currency: CryptoCurrency.Coin): CryptoCurrency.Coin {
        val id = CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.COIN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(
                rawId = currency.id.rawNetworkId,
                derivationPath = SECOND_ACCOUNT_PATH,
            ),
            suffix = CryptoCurrency.ID.Suffix.RawID(rawId = requireNotNull(currency.id.rawCurrencyId).value),
        )
        return currency.copy(id = id)
    }

    internal data class CurrencyModel(val name: String, val currency: CryptoCurrency) {
        override fun toString(): String = name
    }

    internal data class RefreshModel(
        val name: String,
        val vaultsFailure: Throwable? = null,
        val limitsFailure: Throwable? = null,
        val vaultsError: StakingError? = null,
        val limitsError: StakingError? = null,
        val idFailure: StakingIdFactory.Error? = null,
        val fetcherFailure: Throwable? = null,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val SECOND_ACCOUNT_PATH = "m/44'/60'/1'/0/0"
        const val STATUS_ADDRESS = "address"
        val STAKING_ID = EarnProductId("staking")
    }
}