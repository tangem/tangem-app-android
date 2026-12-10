package com.tangem.domain.collectibles.activitylog

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectibleActivityEventsPage
import com.tangem.domain.collectibles.models.CollectibleVaultTransfer
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState.NextPage
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.BatchListSource
import com.tangem.pagination.exception.EndOfPaginationException
import com.tangem.pagination.fetcher.BatchFetcher
import com.tangem.pagination.toBatchFlow
import com.tangem.test.mock.collectibles.MockCollectibles
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class CollectiblesActivityLogManagerTest {

    private val userWalletId = UserWalletId("011")
    private val vault = MockCollectibles.vaultBalance(amount = BigDecimal.ONE)
    private val accountRepository: CollectiblesAccountRepository = mockk {
        coEvery { getStatusSync(userWalletId) } returns
            CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL, vaultBalance = vault)
    }

    @Test
    fun `GIVEN no cache WHEN the first page loads THEN loading gives way to its events, which are stored`() = runTest {
        // Arrange
        val transfer = createTransfer(txHash = "in")
        val repository = FakeRepository(firstPages = listOf(lastPage(transfer)))

        // Act
        val states = collectStates(repository)

        // Assert
        val expectedEvents = mergeCollectibleActivity(transfers = listOf(transfer), historyEvents = emptyList())
        assertThat(states).containsExactly(
            CollectiblesActivityLogState.Loading,
            content(events = expectedEvents),
        ).inOrder()
        assertThat(repository.storedEvents).isEqualTo(expectedEvents)
    }

    @Test
    fun `GIVEN no cache WHEN the first page fails THEN the log is an error`() = runTest {
        // Arrange
        val failure = IllegalStateException("rpc")
        val repository = FakeRepository(firstPages = listOf(BatchFetchResult.Error(failure)))

        // Act
        val states = collectStates(repository)

        // Assert
        assertThat(states.last()).isEqualTo(CollectiblesActivityLogState.Error(failure))
    }

    @Test
    fun `GIVEN a cache WHEN the refresh succeeds THEN the cache shows while refreshing and is then replaced`() =
        runTest {
            // Arrange
            val cached = listOf(createEvent(id = "cached"))
            val fresh = createTransfer(txHash = "fresh")
            val repository = FakeRepository(cachedEvents = cached, firstPages = listOf(lastPage(fresh)))

            // Act
            val states = collectStates(repository)

            // Assert
            assertThat(states.first()).isEqualTo(content(events = cached, isRefreshing = true))
            assertThat(states.last()).isEqualTo(
                content(events = mergeCollectibleActivity(transfers = listOf(fresh), historyEvents = emptyList())),
            )
            assertThat(states).doesNotContain(CollectiblesActivityLogState.Loading)
        }

    @Test
    fun `GIVEN a cache WHEN the refresh fails THEN the cache stays and the failure is reported`() = runTest {
        // Arrange
        val cached = listOf(createEvent(id = "cached"))
        val repository = FakeRepository(
            cachedEvents = cached,
            firstPages = listOf(BatchFetchResult.Error(IllegalStateException("offline"))),
        )

        // Act
        val states = collectStates(repository)

        // Assert
        assertThat(states.last()).isEqualTo(content(events = cached, isRefreshFailed = true))
    }

    @Test
    fun `GIVEN a first page too short to scroll WHEN it loads THEN the next page is loaded on its own`() = runTest {
        // Arrange
        val first = createTransfer(txHash = "first", minutesAgo = 0)
        val second = createTransfer(txHash = "second", minutesAgo = 10)
        val repository = FakeRepository(
            firstPages = listOf(BatchFetchResult.Success(listOf(first), isEmpty = false, isLast = false)),
            nextPages = listOf(lastPage(second)),
        )

        // Act
        val states = collectStates(repository)

        // Assert
        val last = states.last() as CollectiblesActivityLogState.Content
        assertThat(last.events.map(CollectibleActivityEvent::id)).containsExactly("first", "second").inOrder()
        assertThat(last.nextPage).isEqualTo(NextPage.Idle)
    }

    @Test
    fun `GIVEN more pages WHEN the history is merged THEN it reaches back an hour past the oldest transfer`() =
        runTest {
            // Arrange
            val transfers = List(AUTO_LOAD_MORE_TARGET_COUNT) { index ->
                createTransfer(txHash = "tx$index", minutesAgo = index.toLong())
            }
            val oldestMinutesAgo = (AUTO_LOAD_MORE_TARGET_COUNT - 1).toLong()
            val inWindow = createHistoryEvent(id = "inWindow", minutesAgo = oldestMinutesAgo + 59)
            val outOfWindow = createHistoryEvent(id = "outOfWindow", minutesAgo = oldestMinutesAgo + 61)
            val repository = FakeRepository(
                firstPages = listOf(BatchFetchResult.Success(transfers, isEmpty = false, isLast = false)),
                historyPages = listOf(historyPage(inWindow, outOfWindow, nextCursor = "older")),
            )

            // Act
            val states = collectStates(repository)

            // Assert
            val expectedEvents = mergeCollectibleActivity(transfers = transfers, historyEvents = listOf(inWindow))
            assertThat(states.last()).isEqualTo(content(events = expectedEvents))
        }

    @Test
    fun `GIVEN the history fails WHEN the transfers load THEN they show unlabelled and the failure is reported`() =
        runTest {
            // Arrange
            val transfer = createTransfer(txHash = "in")
            val repository = FakeRepository(
                firstPages = listOf(lastPage(transfer)),
                historyFailure = CollectiblesError.Api(IllegalStateException("offline")),
            )

            // Act
            val states = collectStates(repository)

            // Assert
            val expectedEvents = mergeCollectibleActivity(transfers = listOf(transfer), historyEvents = emptyList())
            assertThat(states.last()).isEqualTo(content(events = expectedEvents, isRefreshFailed = true))
        }

    @Test
    fun `GIVEN the last page WHEN the history is read THEN it is read to its beginning`() = runTest {
        // Arrange
        val transfer = createTransfer(txHash = "only")
        val newer = createHistoryEvent(id = "newer", minutesAgo = 0)
        val older = createHistoryEvent(id = "older", minutesAgo = 10_000)
        val repository = FakeRepository(
            firstPages = listOf(lastPage(transfer)),
            historyPages = listOf(
                historyPage(newer, nextCursor = "c1"),
                historyPage(older, nextCursor = null),
            ),
        )

        // Act
        val states = collectStates(repository)

        // Assert
        assertThat(repository.historyCursorRequests).containsExactly(null, "c1").inOrder()
        val expectedEvents = mergeCollectibleActivity(transfers = listOf(transfer), historyEvents = listOf(newer, older))
        assertThat(states.last()).isEqualTo(content(events = expectedEvents))
    }

    @Test
    fun `GIVEN the history covers the loaded transfers WHEN the next page loads THEN it is not read again`() =
        runTest {
            // Arrange
            val transfers = List(AUTO_LOAD_MORE_TARGET_COUNT) { index ->
                createTransfer(txHash = "tx$index", minutesAgo = index.toLong())
            }
            val repository = FakeRepository(
                firstPages = listOf(BatchFetchResult.Success(transfers, isEmpty = false, isLast = false)),
                nextPages = listOf(
                    BatchFetchResult.Success(
                        listOf(createTransfer(txHash = "older", minutesAgo = 60)),
                        isEmpty = false,
                        isLast = false,
                    ),
                ),
                historyPages = listOf(
                    historyPage(createHistoryEvent(id = "old", minutesAgo = 300), nextCursor = "c1"),
                ),
            )

            // Act
            collectStates(repository) { log -> log.loadMore() }

            // Assert
            assertThat(repository.historyCursorRequests).containsExactly(null)
        }

    @Test
    fun `GIVEN a cache whose refresh failed twice WHEN more is asked for again THEN it still refreshes`() = runTest {
        // Arrange
        val transfers = List(AUTO_LOAD_MORE_TARGET_COUNT) { index ->
            createTransfer(txHash = "tx$index", minutesAgo = index.toLong())
        }
        val olderTransfer = createTransfer(txHash = "older", minutesAgo = 60)
        val repository = FakeRepository(
            cachedEvents = listOf(createEvent(id = "cached")),
            firstPages = listOf(
                BatchFetchResult.Error(IllegalStateException("offline")),
                BatchFetchResult.Error(IllegalStateException("still offline")),
                BatchFetchResult.Success(transfers, isEmpty = false, isLast = false),
            ),
            nextPages = listOf(lastPage(olderTransfer)),
        )

        // Act
        val states = collectStates(repository, isFetchImmediate = true) { log ->
            log.loadMore()
            log.loadMore()
        }

        // Assert
        assertThat(repository.requestedConfigs).hasSize(3)
        val expectedEvents = mergeCollectibleActivity(transfers = transfers + olderTransfer, historyEvents = emptyList())
        assertThat(states.last()).isEqualTo(content(events = expectedEvents))
    }

    @Test
    fun `GIVEN the next page fails WHEN it is loaded THEN the shown events stay and the footer fails`() = runTest {
        // Arrange
        val transfers = List(AUTO_LOAD_MORE_TARGET_COUNT) { index ->
            createTransfer(txHash = "tx$index", minutesAgo = index.toLong())
        }
        val repository = FakeRepository(
            firstPages = listOf(BatchFetchResult.Success(transfers, isEmpty = false, isLast = false)),
            nextPages = listOf(BatchFetchResult.Error(IllegalStateException("rpc"))),
        )

        // Act
        val states = collectStates(repository) { log -> log.loadMore() }

        // Assert
        val last = states.last() as CollectiblesActivityLogState.Content
        assertThat(last.events).hasSize(AUTO_LOAD_MORE_TARGET_COUNT)
        assertThat(last.nextPage).isEqualTo(NextPage.Failed)
    }

    @Test
    fun `GIVEN a refresh under way WHEN more is asked for THEN the next page loads once the refresh ends`() = runTest {
        // Arrange
        val transfers = List(AUTO_LOAD_MORE_TARGET_COUNT) { index ->
            createTransfer(txHash = "tx$index", minutesAgo = index.toLong())
        }
        val repository = FakeRepository(
            firstPages = listOf(BatchFetchResult.Success(transfers, isEmpty = false, isLast = false)),
            nextPages = listOf(lastPage(createTransfer(txHash = "older", minutesAgo = 60))),
        )

        // Act
        val states = collectStates(repository, duringRefresh = { log -> log.loadMore() })

        // Assert
        val last = states.last() as CollectiblesActivityLogState.Content
        assertThat(last.events.map(CollectibleActivityEvent::id)).contains("older")
    }

    @Test
    fun `GIVEN a refresh under way WHEN more is asked for twice THEN only one page loads`() = runTest {
        // Arrange
        val transfers = List(AUTO_LOAD_MORE_TARGET_COUNT) { index ->
            createTransfer(txHash = "tx$index", minutesAgo = index.toLong())
        }
        val repository = FakeRepository(
            firstPages = listOf(BatchFetchResult.Success(transfers, isEmpty = false, isLast = false)),
            nextPages = listOf(
                BatchFetchResult.Success(
                    listOf(createTransfer(txHash = "second", minutesAgo = 60)),
                    isEmpty = false,
                    isLast = false,
                ),
                lastPage(createTransfer(txHash = "third", minutesAgo = 120)),
            ),
        )

        // Act
        val states = collectStates(
            repository,
            duringRefresh = { log ->
                coroutineScope {
                    launch { log.loadMore() }
                    launch { log.loadMore() }
                }
            },
        )

        // Assert
        val last = states.last() as CollectiblesActivityLogState.Content
        assertThat(last.events.map(CollectibleActivityEvent::id)).contains("second")
        assertThat(last.events.map(CollectibleActivityEvent::id)).doesNotContain("third")
    }

    @Test
    fun `GIVEN a cache whose refresh failed WHEN more is asked for THEN it refreshes and loads the next page`() =
        runTest {
            // Arrange
            val transfers = List(AUTO_LOAD_MORE_TARGET_COUNT) { index ->
                createTransfer(txHash = "tx$index", minutesAgo = index.toLong())
            }
            val repository = FakeRepository(
                cachedEvents = listOf(createEvent(id = "cached")),
                firstPages = listOf(
                    BatchFetchResult.Error(IllegalStateException("offline")),
                    BatchFetchResult.Success(transfers, isEmpty = false, isLast = false),
                ),
                nextPages = listOf(lastPage(createTransfer(txHash = "older", minutesAgo = 60))),
            )

            // Act
            val states = collectStates(repository) { log -> log.loadMore() }

            // Assert
            val last = states.last() as CollectiblesActivityLogState.Content
            assertThat(last.isRefreshFailed).isFalse()
            assertThat(last.events.map(CollectibleActivityEvent::id)).contains("older")
            assertThat(last.events.map(CollectibleActivityEvent::id)).doesNotContain("cached")
        }

    @Test
    fun `GIVEN transfers of various amounts WHEN loaded THEN only incoming ones under a cent are hidden`() = runTest {
        // Arrange
        val repository = FakeRepository(
            firstPages = listOf(
                lastPage(
                    createTransfer(txHash = "zero", amount = BigDecimal.ZERO),
                    createTransfer(txHash = "dust", minutesAgo = 1, amount = BigDecimal("0.009999")),
                    createTransfer(txHash = "cent", minutesAgo = 2, amount = BigDecimal("0.01")),
                    createTransfer(txHash = "deposit", minutesAgo = 3, amount = BigDecimal("5")),
                    createTransfer(txHash = "tinyOut", minutesAgo = 4, amount = BigDecimal("0.000001"), isOutgoing = true),
                ),
            ),
        )

        // Act
        val states = collectStates(repository)

        // Assert
        val last = states.last() as CollectiblesActivityLogState.Content
        assertThat(last.events.map(CollectibleActivityEvent::id)).containsExactly("cent", "deposit", "tinyOut").inOrder()
    }

    @Test
    fun `GIVEN a first page of dust WHEN it loads THEN the next page loads to fill the screen`() = runTest {
        // Arrange
        val dust = List(AUTO_LOAD_MORE_TARGET_COUNT) { index ->
            createTransfer(txHash = "dust$index", minutesAgo = index.toLong(), amount = BigDecimal("0.001"))
        }
        val repository = FakeRepository(
            firstPages = listOf(BatchFetchResult.Success(dust, isEmpty = false, isLast = false)),
            nextPages = listOf(lastPage(createTransfer(txHash = "older", minutesAgo = 60))),
        )

        // Act
        val states = collectStates(repository)

        // Assert
        val last = states.last() as CollectiblesActivityLogState.Content
        assertThat(last.events.map(CollectibleActivityEvent::id)).containsExactly("older")
    }

    @Test
    fun `GIVEN a stored vault WHEN refreshed THEN its history is read for that vault`() = runTest {
        // Arrange
        val repository = FakeRepository(firstPages = listOf(lastPage()))

        // Act
        collectStates(repository)

        // Assert
        assertThat(repository.requestedConfigs).containsExactly(
            CollectibleVaultTransfersListConfig(userWalletId = userWalletId, vault = vault),
        )
    }

    /**
     * @param duringRefresh runs in its own coroutine right after the refresh is asked for, so it sees it under way
     * @param isFetchImmediate a page fails or loads before any collector sees it loading, as a fast failure does
     */
    private suspend fun TestScope.collectStates(
        repository: FakeRepository,
        duringRefresh: (suspend (CollectiblesActivityLogManager) -> Unit)? = null,
        isFetchImmediate: Boolean = false,
        afterLoad: suspend (CollectiblesActivityLogManager) -> Unit = {},
    ): List<CollectiblesActivityLogState> {
        repository.fetchDispatcher = if (isFetchImmediate) {
            UnconfinedTestDispatcher(testScheduler)
        } else {
            StandardTestDispatcher(testScheduler)
        }
        // advanceUntilIdle() leaves backgroundScope alone, so the log runs in a child scope cancelled at the end
        val logJob = Job()
        val logScope = this + logJob
        val log = CollectiblesActivityLogManager(
            userWalletId = userWalletId,
            repository = repository,
            accountRepository = accountRepository,
            scope = logScope,
        )
        val states = mutableListOf<CollectiblesActivityLogState>()
        logScope.launch { log.state.toList(states) }

        log.refresh()
        duringRefresh?.let { action -> logScope.launch { action(log) } }
        advanceUntilIdle()
        afterLoad(log)
        advanceUntilIdle()
        logJob.cancel()
        return states
    }

    private fun lastPage(vararg transfers: CollectibleVaultTransfer) =
        BatchFetchResult.Success(transfers.toList(), isEmpty = transfers.isEmpty(), isLast = true)

    private fun content(
        events: List<CollectibleActivityEvent>,
        isRefreshing: Boolean = false,
        isRefreshFailed: Boolean = false,
    ) = CollectiblesActivityLogState.Content(
        events = events,
        isRefreshing = isRefreshing,
        isRefreshFailed = isRefreshFailed,
        nextPage = NextPage.Idle,
    )

    private fun createTransfer(
        txHash: String,
        minutesAgo: Long = 0,
        amount: BigDecimal = BigDecimal("10"),
        isOutgoing: Boolean = false,
    ) = CollectibleVaultTransfer(
        txHash = txHash,
        occurredAt = NOW.minus(Duration.ofMinutes(minutesAgo)),
        isOutgoing = isOutgoing,
        amount = amount,
        counterpartyAddress = "sender",
    )

    private fun createEvent(id: String) = CollectibleActivityEvent.FundsAdded(
        id = id,
        occurredAt = NOW,
        txId = id,
        txHash = id,
        amount = BigDecimal("10"),
        fromAddress = "sender",
    )

    private fun historyPage(vararg events: CollectibleActivityEvent, nextCursor: String?) =
        CollectibleActivityEventsPage(events = events.toList(), nextCursor = nextCursor)

    private fun createHistoryEvent(id: String, minutesAgo: Long) = CollectibleActivityEvent.PackPurchased(
        id = id,
        occurredAt = NOW.minus(Duration.ofMinutes(minutesAgo)),
        txId = id,
        txHash = id,
        amount = BigDecimal("51"),
        machineName = "Machine",
    )

    private class FakeRepository(
        private val cachedEvents: List<CollectibleActivityEvent>? = null,
        firstPages: List<BatchFetchResult<List<CollectibleVaultTransfer>>>,
        nextPages: List<BatchFetchResult<List<CollectibleVaultTransfer>>> = emptyList(),
        historyPages: List<CollectibleActivityEventsPage> = emptyList(),
        private val historyFailure: CollectiblesError? = null,
    ) : CollectiblesActivityLogRepository {

        lateinit var fetchDispatcher: CoroutineDispatcher
        var storedEvents: List<CollectibleActivityEvent>? = null
        val historyCursorRequests = mutableListOf<String?>()
        val requestedConfigs = mutableListOf<CollectibleVaultTransfersListConfig>()

        private val firstPages = ArrayDeque(firstPages)
        private val nextPages = ArrayDeque(nextPages)
        private val historyPages = ArrayDeque(historyPages)

        override fun getVaultTransfersBatchFlow(
            context: CollectibleVaultTransfersBatchingContext,
            batchSize: Int,
        ): CollectibleVaultTransfersBatchFlow = BatchListSource(
            fetchDispatcher = fetchDispatcher,
            context = context,
            generateNewKey = { keys -> keys.lastOrNull()?.inc() ?: 0 },
            batchFetcher = object : BatchFetcher<CollectibleVaultTransfersListConfig, List<CollectibleVaultTransfer>> {
                override suspend fun fetchFirst(
                    requestParams: CollectibleVaultTransfersListConfig,
                ): BatchFetchResult<List<CollectibleVaultTransfer>> {
                    requestedConfigs += requestParams
                    return firstPages.removeFirst()
                }

                override suspend fun fetchNext(
                    overrideRequestParams: CollectibleVaultTransfersListConfig?,
                    lastResult: BatchFetchResult<List<CollectibleVaultTransfer>>,
                ) = nextPages.removeFirstOrNull() ?: BatchFetchResult.Error(EndOfPaginationException())
            },
        ).toBatchFlow()

        override suspend fun getHistoryEventsPage(
            userWalletId: UserWalletId,
            cursor: String?,
            limit: Int,
        ): Either<CollectiblesError, CollectibleActivityEventsPage> {
            historyCursorRequests += cursor
            historyFailure?.let { error -> return error.left() }
            return (historyPages.removeFirstOrNull() ?: CollectibleActivityEventsPage(emptyList(), null)).right()
        }

        override suspend fun getCachedEvents(userWalletId: UserWalletId) = cachedEvents

        override suspend fun storeEvents(
            userWalletId: UserWalletId,
            events: List<CollectibleActivityEvent>,
            cachedCount: Int,
        ) {
            storedEvents = events
        }

        override suspend fun getEvent(userWalletId: UserWalletId, eventId: String) = null

        override fun clearShownEvents(userWalletId: UserWalletId) = Unit

        override suspend fun clear(userWalletIds: List<UserWalletId>) = Unit
    }

    private companion object {
        const val AUTO_LOAD_MORE_TARGET_COUNT = 20
        val NOW: Instant = Instant.parse("2026-11-26T12:00:00Z")
    }
}