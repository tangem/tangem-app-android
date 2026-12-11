package com.tangem.features.earn.vault.impl.supplier

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.network.MockNetworkStatusFactory
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.domain.models.network.NetworkStatus
import com.tangem.domain.models.quote.QuoteStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.networks.single.SingleNetworkStatusProducer
import com.tangem.domain.networks.single.SingleNetworkStatusSupplier
import com.tangem.domain.quotes.single.SingleQuoteStatusProducer
import com.tangem.domain.quotes.single.SingleQuoteStatusSupplier
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.vault.impl.supplier.FakeEarnVaultRepository.PositionsUpdate
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory.createPosition
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import com.tangem.test.core.TestFlowProducerTools
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.earn.MockEarnVault.createMarket
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class DefaultVaultProducerTest {

    private val userWalletId = UserWalletId("011")
    private val currencies = MockCryptoCurrencyFactory()
    private val eth = currencies.createCoin(Blockchain.Ethereum)
    private val pol = currencies.createCoin(Blockchain.Polygon)
    private val ethMarket = createMarket(networkId = eth.network.rawId)

    private val accountListSupplier: SingleAccountListSupplier = mockk()
    private val networkStatusSupplier: SingleNetworkStatusSupplier = mockk()
    private val quoteStatusSupplier: SingleQuoteStatusSupplier = mockk()
    private val getUserWallet: GetUserWalletUseCase = mockk()
    private val toggles: EarnFeatureToggles = mockk()

    private val accountCurrencies = MutableStateFlow<List<CryptoCurrency>>(listOf(eth))
    private val ethStatus = MutableStateFlow(verified(eth.network, ADDRESS, StatusSource.ACTUAL))
    private val polStatus = MutableStateFlow(verified(pol.network, OTHER_ADDRESS, StatusSource.ACTUAL))
    private var repository = FakeEarnVaultRepository()
    private var depositLocks = VaultDepositLocks()

    @BeforeEach
    fun setUp() {
        clearMocks(accountListSupplier, networkStatusSupplier, quoteStatusSupplier, getUserWallet, toggles)
        repository = FakeEarnVaultRepository().apply { markets.value = listOf(ethMarket) }
        depositLocks = VaultDepositLocks()
        accountCurrencies.value = listOf(eth)
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.ACTUAL)
        polStatus.value = verified(pol.network, OTHER_ADDRESS, StatusSource.ACTUAL)

        every { toggles.isGauntletVaultEnabled } returns true
        every { getUserWallet.invokeFlow(userWalletId) } returns flowOf(mockk<UserWallet.Hot>().right())
        every { accountListSupplier(userWalletId) } returns accountLists()
        every { networkStatusSupplier(SingleNetworkStatusProducer.Params(userWalletId, eth.network)) } returns ethStatus
        every { networkStatusSupplier(SingleNetworkStatusProducer.Params(userWalletId, pol.network)) } returns polStatus
        every { quoteStatusSupplier(any<SingleQuoteStatusProducer.Params>()) } answers {
            MutableStateFlow(quote(firstArg<SingleQuoteStatusProducer.Params>().rawCurrencyId))
        }
    }

    @Test
    fun `GIVEN single currency wallet WHEN produce THEN NoMarkets`() = runTest {
        // Arrange
        every { getUserWallet.invokeFlow(userWalletId) } returns flowOf(
            mockk<UserWallet.Cold> { every { isMultiCurrency } returns false }.right(),
        )

        // Act
        val actual = createProducer().produce().first()

        // Assert
        assertThat(actual).isEqualTo(VaultSnapshot.NoMarkets)
    }

    @Test
    fun `GIVEN markets never read and update fails WHEN produce THEN Loading then Failed`() = runTest {
        // Arrange
        repository.markets.value = null
        repository.marketsError = EarnVaultError.VaultUnavailable

        // Act & Assert
        createProducer().produce().test {
            assertThat(awaitItem()).isEqualTo(VaultSnapshot.Loading)
            assertThat(awaitItem()).isEqualTo(VaultSnapshot.Failed)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(repository.marketUpdates).hasSize(1)
    }

    @Test
    fun `GIVEN no network and a held market WHEN produce THEN the held position shows on the stale market`() = runTest {
        // Arrange
        repository.markets.value = null
        repository.marketsError = EarnVaultError.VaultUnavailable
        repository.heldMarkets.value = listOf(ethMarket)
        val held = createPosition().copy(isStale = true, isEarnedStale = true)
        repository.heldPositions = mapOf(ADDRESS to positions(held))
        repository.positionsError = EarnVaultError.VaultUnavailable

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ONLY_CACHE }

        // Assert
        val expected = ethSnapshot(VaultPositionState.Unknown(last = held), StatusSource.ONLY_CACHE)
        val staleMarket = expected.markets.mapValues { (_, state) -> state.copy(market = ethMarket.copy(isStale = true)) }
        assertThat(actual).isEqualTo(expected.copy(markets = staleMarket))
    }

    @Test
    fun `GIVEN no network and nothing held WHEN produce THEN Failed`() = runTest {
        // Arrange
        repository.markets.value = null
        repository.marketsError = EarnVaultError.VaultUnavailable

        // Act
        val actual = createProducer().produce().first { it != VaultSnapshot.Loading }

        // Assert
        assertThat(actual).isEqualTo(VaultSnapshot.Failed)
    }

    @Test
    fun `GIVEN markets never read WHEN produce THEN reads them once`() = runTest {
        // Arrange
        repository.markets.value = null
        repository.marketsOnUpdate = listOf(ethMarket)

        // Act
        val actual = createProducer().produce().first { it.markets.isNotEmpty() }

        // Assert
        assertThat(actual.markets.keys).containsExactly(VaultMarketKey(eth.id, ethMarket.id.vaultId))
        assertThat(repository.marketUpdates).hasSize(1)
    }

    @Test
    fun `GIVEN no matching currency WHEN produce THEN NoMarkets`() = runTest {
        // Arrange
        repository.markets.value = listOf(createMarket(networkId = pol.network.rawId))

        // Act
        val actual = createProducer().produce().first()

        // Assert
        assertThat(actual).isEqualTo(VaultSnapshot.NoMarkets)
    }

    @Test
    fun `GIVEN position in store WHEN produce THEN Loaded with ACTUAL`() = runTest {
        // Arrange
        val position = createPosition()
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(position))

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ACTUAL }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Loaded(position), StatusSource.ACTUAL))
    }

    @Test
    fun `GIVEN stale position WHEN produce THEN source ONLY_CACHE`() = runTest {
        // Arrange
        val position = createPosition(isStale = true)
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(position))

        // Act
        val actual = createProducer().produce().first { it.loadedPosition() != null }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Loaded(position), StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN market in unavailable WHEN produce THEN Unknown with ONLY_CACHE`() = runTest {
        // Arrange
        repository.positionsOnUpdate = mapOf(
            ADDRESS to EarnVaultPositions(items = emptyList(), unavailable = setOf(ethMarket.id)),
        )

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ONLY_CACHE }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Unknown(last = null), StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN deposit sent from the app WHEN produce THEN its lock reaches the market of the address`() = runTest {
        // Arrange
        val position = createPosition()
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(position))
        val sentAt = Instant.parse("2026-12-11T11:00:00Z")
        lockDeposit(owner = ADDRESS, sentAt = sentAt)
        val lockedUntil = sentAt + 1.hours

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ACTUAL }

        // Assert
        val expected = ethSnapshot(VaultPositionState.Loaded(position), StatusSource.ACTUAL)
        val key = VaultMarketKey(eth.id, ethMarket.id.vaultId)
        assertThat(actual).isEqualTo(
            expected.copy(markets = mapOf(key to expected.markets.getValue(key).copy(depositLockedUntil = lockedUntil))),
        )
    }

    @Test
    fun `GIVEN deposit lock of another address WHEN produce THEN the market carries no deposit lock`() = runTest {
        // Arrange
        val position = createPosition()
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(position))
        lockDeposit(owner = OTHER_ADDRESS, sentAt = Instant.parse("2026-12-11T11:00:00Z"))

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ACTUAL }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Loaded(position), StatusSource.ACTUAL))
    }

    @Test
    fun `GIVEN market in unavailable with last known item WHEN produce THEN Unknown with that item`() = runTest {
        // Arrange
        val position = createPosition(isStale = true, isEarnedStale = true)
        repository.positionsOnUpdate = mapOf(
            ADDRESS to EarnVaultPositions(items = listOf(position), unavailable = setOf(ethMarket.id)),
        )

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ONLY_CACHE }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Unknown(last = position), StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN market delisted while position held WHEN produce THEN last position stays in delisted`() = runTest {
        // Arrange
        val stale = createPosition(isStale = true, isEarnedStale = true)
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(createPosition()))
        val snapshots = collectSnapshots()
        settle()

        // Act
        repository.positionsOnUpdate = mapOf(
            ADDRESS to EarnVaultPositions(items = listOf(stale), unavailable = setOf(ethMarket.id)),
        )
        repository.markets.value = emptyList()
        settle()

        // Assert
        assertThat(snapshots.last()).isEqualTo(
            VaultSnapshot(
                markets = emptyMap(),
                source = StatusSource.ACTUAL,
                delisted = ethSnapshot(VaultPositionState.Unknown(last = stale), StatusSource.ONLY_CACHE).markets,
            ),
        )
    }

    @Test
    fun `GIVEN market delisted WHEN backend still reports the position THEN it stays in delisted marked stale`() =
        runTest {
            // Arrange
            val position = createPosition()
            repository.positionsOnUpdate = mapOf(ADDRESS to positions(position))
            val snapshots = collectSnapshots()
            settle()

            // Act
            repository.markets.value = emptyList()
            settle()

            // Assert
            assertThat(snapshots.last()).isEqualTo(
                VaultSnapshot(
                    markets = emptyMap(),
                    source = StatusSource.ACTUAL,
                    delisted = ethSnapshot(VaultPositionState.Loaded(position), StatusSource.ONLY_CACHE).markets,
                ),
            )
        }

    @Test
    fun `GIVEN market held before restart WHEN marked unavailable THEN stale position in delisted`() =
        runTest {
            // Arrange
            val stale = createPosition(isStale = true, isEarnedStale = true)
            repository.markets.value = emptyList()
            repository.heldMarkets.value = listOf(ethMarket)
            repository.positionsOnUpdate = mapOf(
                ADDRESS to EarnVaultPositions(items = listOf(stale), unavailable = setOf(ethMarket.id)),
            )

            // Act
            val actual = createProducer().produce().first { snapshot ->
                snapshot.delisted.values.any { it.position != VaultPositionState.Loading }
            }

            // Assert
            assertThat(actual).isEqualTo(
                VaultSnapshot(
                    markets = emptyMap(),
                    source = StatusSource.ACTUAL,
                    delisted = ethSnapshot(VaultPositionState.Unknown(last = stale), StatusSource.ONLY_CACHE).markets,
                ),
            )
        }

    @Test
    fun `GIVEN held market still listed WHEN produce THEN it is not delisted`() = runTest {
        // Arrange
        val position = createPosition()
        repository.heldMarkets.value = listOf(ethMarket)
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(position))

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ACTUAL }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Loaded(position), StatusSource.ACTUAL))
    }

    @Test
    fun `GIVEN delisted market WHEN backend reports no position there THEN it leaves the snapshot`() = runTest {
        // Arrange
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(createPosition()))
        val snapshots = collectSnapshots()
        settle()

        // Act
        repository.positionsOnUpdate = mapOf(ADDRESS to positions())
        repository.markets.value = emptyList()
        settle()

        // Assert
        assertThat(snapshots.last()).isEqualTo(VaultSnapshot.NoMarkets)
    }

    @Test
    fun `GIVEN positions without market item WHEN produce THEN None`() = runTest {
        // Arrange
        repository.positionsOnUpdate = mapOf(ADDRESS to positions())

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ACTUAL }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.None, StatusSource.ACTUAL))
    }

    @Test
    fun `GIVEN stored position and failing update WHEN produce THEN Unknown with last position`() = runTest {
        // Arrange
        val position = createPosition()
        repository.storePositions(eth.network.rawId, ADDRESS, positions(position))
        repository.positionsError = EarnVaultError.VaultUnavailable

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ONLY_CACHE }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Unknown(last = position), StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN failed update WHEN next network refresh cycle THEN positions requested again`() = runTest {
        // Arrange
        repository.positionsError = EarnVaultError.VaultUnavailable
        startCollecting()
        settle()

        // Act
        repository.positionsError = null
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.CACHE)
        settle()
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.ACTUAL, balance = BigDecimal("3"))
        settle()

        // Assert
        assertThat(repository.positionUpdates).hasSize(2)
    }

    @Test
    fun `GIVEN conflated refresh without cached step WHEN actual status arrives THEN positions requested`() = runTest {
        // Arrange
        startCollecting()
        settle()

        // Act
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.ACTUAL, balance = BigDecimal("3"))
        settle()

        // Assert
        assertThat(repository.positionUpdates).hasSize(2)
    }

    @Test
    fun `GIVEN position held on disk and no network WHEN produce THEN Unknown with the held position`() = runTest {
        // Arrange
        val held = createPosition().copy(isStale = true, isEarnedStale = true)
        repository.heldPositions = mapOf(ADDRESS to positions(held))
        repository.positionsError = EarnVaultError.VaultUnavailable

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ONLY_CACHE }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Unknown(last = held), StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN own update failed WHEN another reader stores positions THEN they are shown as loaded`() = runTest {
        // Arrange
        repository.storePositions(eth.network.rawId, ADDRESS, positions(createPosition()))
        repository.positionsError = EarnVaultError.VaultUnavailable
        val producer = createProducer()
        val fresh = createPosition(balance = BigDecimal("5"))

        // Act
        var actual: VaultSnapshot? = null
        producer.produce().test {
            awaitItemWhere { it.source == StatusSource.ONLY_CACHE }
            repository.storePositions(eth.network.rawId, ADDRESS, positions(fresh))
            actual = awaitItemWhere { it.source == StatusSource.ACTUAL }
            cancelAndIgnoreRemainingEvents()
        }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Loaded(fresh), StatusSource.ACTUAL))
    }

    @Test
    fun `GIVEN read returned equal positions WHEN next read fails THEN Unknown with ONLY_CACHE`() = runTest {
        // Arrange
        val position = createPosition()
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(position))
        val emitted = mutableListOf<VaultSnapshot>()
        val producer = createProducer()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { producer.produce().toList(emitted) }
        settle()
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.ACTUAL, balance = BigDecimal("3"))
        settle()

        // Act
        repository.positionsError = EarnVaultError.VaultUnavailable
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.ACTUAL, balance = BigDecimal("4"))
        settle()

        // Assert
        assertThat(emitted.last()).isEqualTo(
            ethSnapshot(
                position = VaultPositionState.Unknown(last = position),
                source = StatusSource.ONLY_CACHE,
                balance = BigDecimal("4"),
            ),
        )
        assertThat(repository.positionUpdates).hasSize(3)
    }

    @Test
    fun `GIVEN refresh failed and status only cache WHEN produce THEN positions requested`() = runTest {
        // Arrange
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.ONLY_CACHE)
        repository.positionsOnUpdate = mapOf(ADDRESS to positions())

        // Act
        val actual = createProducer().produce().first { it.single().position == VaultPositionState.None }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.None, StatusSource.ONLY_CACHE))
        assertThat(repository.positionUpdates).hasSize(1)
    }

    @Test
    fun `GIVEN toggle turned on after producer created WHEN collected THEN markets shown`() = runTest {
        // Arrange
        every { toggles.isGauntletVaultEnabled } returns false
        val producer = createProducer()
        every { toggles.isGauntletVaultEnabled } returns true

        // Act
        val actual = producer.produce().first { it.markets.isNotEmpty() }

        // Assert
        assertThat(actual.markets.keys).containsExactly(VaultMarketKey(eth.id, ethMarket.id.vaultId))
    }

    @Test
    fun `GIVEN cache then actual status WHEN produce THEN one request`() = runTest {
        // Arrange
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.CACHE)
        startCollecting()
        settle()

        // Act
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.ACTUAL)
        settle()

        // Assert
        assertThat(repository.positionUpdates).containsExactly(
            PositionsUpdate(
                userWalletId = userWalletId,
                networkId = eth.network.rawId,
                address = ADDRESS,
                refresh = false,
            ),
        )
    }

    @Test
    fun `GIVEN cache status WHEN produce THEN position Loading and no request`() = runTest {
        // Arrange
        ethStatus.value = verified(eth.network, ADDRESS, StatusSource.CACHE)

        // Act
        val actual = createProducer().produce().first { it.isNetworkRead() }

        // Assert
        assertThat(actual).isEqualTo(ethSnapshot(VaultPositionState.Loading, StatusSource.CACHE))
        assertThat(repository.positionUpdates).isEmpty()
    }

    @Test
    fun `GIVEN network unreachable without address WHEN produce THEN Unknown with network source`() = runTest {
        // Arrange
        ethStatus.value = MockNetworkStatusFactory.createUnreachable(eth.network)

        // Act
        val actual = createProducer().produce().first { it.isNetworkRead() }

        // Assert
        val expected = ethSnapshot(
            position = VaultPositionState.Unknown(last = null),
            source = StatusSource.ACTUAL,
            address = null,
            balance = null,
        )
        assertThat(actual).isEqualTo(expected)
        assertThat(repository.positionUpdates).isEmpty()
    }

    @Test
    fun `GIVEN missed derivation WHEN produce THEN None`() = runTest {
        // Arrange
        ethStatus.value = MockNetworkStatusFactory.createMissedDerivation(eth.network)

        // Act
        val actual = createProducer().produce().first { it.isNetworkRead() }

        // Assert
        val expected = ethSnapshot(
            position = VaultPositionState.None,
            source = StatusSource.ACTUAL,
            address = null,
            balance = null,
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN coins on two networks WHEN produce THEN positions requested per address`() = runTest {
        // Arrange
        accountCurrencies.value = listOf(eth, pol)
        repository.markets.value = listOf(ethMarket, createMarket(networkId = pol.network.rawId))
        startCollecting()

        // Act
        settle()

        // Assert
        assertThat(repository.positionUpdates).containsExactly(
            PositionsUpdate(
                userWalletId = userWalletId,
                networkId = eth.network.rawId,
                address = ADDRESS,
                refresh = false,
            ),
            PositionsUpdate(
                userWalletId = userWalletId,
                networkId = pol.network.rawId,
                address = OTHER_ADDRESS,
                refresh = false,
            ),
        )
    }

    @Test
    fun `GIVEN network without stored status WHEN produce THEN other network markets shown`() = runTest {
        // Arrange
        val polMarket = createMarket(networkId = pol.network.rawId)
        val position = createPosition()
        accountCurrencies.value = listOf(eth, pol)
        repository.markets.value = listOf(ethMarket, polMarket)
        repository.positionsOnUpdate = mapOf(ADDRESS to positions(position))
        every { networkStatusSupplier(SingleNetworkStatusProducer.Params(userWalletId, pol.network)) } returns
            emptyFlow()

        // Act
        val actual = createProducer().produce().first { snapshot ->
            snapshot.markets[VaultMarketKey(eth.id, ethMarket.id.vaultId)]?.position == VaultPositionState.Loaded(position)
        }

        // Assert
        assertThat(actual.markets[VaultMarketKey(pol.id, polMarket.id.vaultId)]?.position)
            .isEqualTo(VaultPositionState.Loading)
        assertThat(actual.source).isEqualTo(StatusSource.CACHE)
    }

    @Test
    fun `GIVEN two vaults for coin WHEN produce THEN one request and two market states`() = runTest {
        // Arrange
        val second = createMarket(vaultId = "second", networkId = eth.network.rawId)
        repository.markets.value = listOf(ethMarket, second)
        repository.positionsOnUpdate = mapOf(ADDRESS to positions())

        // Act
        val actual = createProducer().produce().first { it.source == StatusSource.ACTUAL }

        // Assert
        assertThat(actual.markets.keys).containsExactly(
            VaultMarketKey(eth.id, ethMarket.id.vaultId),
            VaultMarketKey(eth.id, second.id.vaultId),
        )
        assertThat(repository.positionUpdates).hasSize(1)
    }

    private suspend fun ReceiveTurbine<VaultSnapshot>.awaitItemWhere(
        predicate: (VaultSnapshot) -> Boolean,
    ): VaultSnapshot {
        while (true) {
            val item = awaitItem()
            if (predicate(item)) return item
        }
    }

    private fun TestScope.startCollecting() {
        val producer = createProducer()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { producer.produce().collect() }
    }

    private fun TestScope.collectSnapshots(): List<VaultSnapshot> {
        val producer = createProducer()
        val snapshots = mutableListOf<VaultSnapshot>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { producer.produce().collect(snapshots::add) }
        return snapshots
    }

    private fun TestScope.settle() {
        advanceUntilIdle()
        runCurrent()
    }

    private fun ethSnapshot(
        position: VaultPositionState,
        source: StatusSource,
        address: String? = ADDRESS,
        balance: BigDecimal? = BigDecimal("2"),
    ) = VaultSnapshot(
        markets = mapOf(
            VaultMarketKey(eth.id, ethMarket.id.vaultId) to VaultMarketState(
                currency = eth,
                market = ethMarket,
                address = address,
                balance = balance,
                fiatRate = FIAT_RATE,
                hasPendingTx = false,
                position = position,
                source = source,
            ),
        ),
        source = source,
    )

    /** Skips the loading state every network starts with */
    private fun VaultSnapshot.isNetworkRead() = markets.isNotEmpty() && markets.values.none { it.fiatRate == null }

    private fun VaultSnapshot.single(): VaultMarketState = markets.values.single()

    private fun VaultSnapshot.loadedPosition() = (single().position as? VaultPositionState.Loaded)?.position

    private fun positions(vararg items: EarnVaultPosition) =
        EarnVaultPositions(items = items.toList(), unavailable = emptySet())

    private fun TestScope.createProducer() = DefaultVaultProducer(
        params = VaultProducer.Params(userWalletId),
        flowProducerTools = TestFlowProducerTools(backgroundScope, StandardTestDispatcher(testScheduler)),
        earnFeatureToggles = toggles,
        getUserWalletUseCase = getUserWallet,
        accountListSupplier = accountListSupplier,
        networkStatusSupplier = networkStatusSupplier,
        quoteStatusSupplier = quoteStatusSupplier,
        repository = repository,
        matcher = VaultMarketMatcher(),
        depositLocks = depositLocks,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    )

    private fun accountLists(): Flow<AccountList> = flow {
        accountCurrencies.collect { list ->
            emit(mockk<AccountList> { every { flattenCurrencies() } returns list })
        }
    }

    private fun verified(
        network: Network,
        address: String,
        source: StatusSource,
        balance: BigDecimal = BigDecimal("2"),
    ) = MockNetworkStatusFactory.createVerified(network = network, source = source) { verified ->
        verified.copy(
            address = NetworkAddress.Single(NetworkAddress.Address(address, NetworkAddress.Address.Type.Primary)),
            amounts = mapOf(
                eth.id to NetworkStatus.Amount.Loaded(balance),
                pol.id to NetworkStatus.Amount.Loaded(balance),
            ),
        )
    }

    private fun quote(rawCurrencyId: CryptoCurrency.RawID) = QuoteStatus(
        rawCurrencyId = rawCurrencyId,
        value = mockk<QuoteStatus.Data> { every { fiatRate } returns FIAT_RATE },
    )

    private fun lockDeposit(owner: String, sentAt: Instant) {
        depositLocks.lockDeposit(
            batch = VaultBatchTestFactory.createVerifiedDeposit(owner = owner, market = ethMarket.copy(unitLock = 1.hours)),
            sentAt = sentAt,
            txHash = "0xdeposit",
        )
    }

    private companion object {
        const val ADDRESS = "0xAbCd000000000000000000000000000000000001"
        const val OTHER_ADDRESS = "0x2222222222222222222222222222222222222222"
        val FIAT_RATE = BigDecimal("3000")
    }
}