package com.tangem.features.collectibles.impl.inventory.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleInventoryListType
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.usecase.ObserveCollectiblesInventoryUseCase
import com.tangem.domain.collectibles.usecase.RefreshCollectiblesInventoryUseCase
import com.tangem.domain.collectibles.usecase.SearchCollectiblesInventoryUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.impl.createImages
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.time.CollectiblesClock
import com.tangem.features.collectibles.impl.inventory.CollectiblesInventoryComponent
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM.ContentUM
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM.ItemUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

internal class CollectiblesInventoryModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val observeInventoryUseCase: ObserveCollectiblesInventoryUseCase = mockk()
    private val searchInventoryUseCase: SearchCollectiblesInventoryUseCase = mockk()
    private val refreshInventoryUseCase: RefreshCollectiblesInventoryUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)

    private val ticks = MutableStateFlow(NOW)
    private val clock: CollectiblesClock = mockk()

    private val buybackSource = MutableSharedFlow<List<CollectibleInventoryItem>?>(replay = 1)
    private val collectionSource = MutableSharedFlow<List<CollectibleInventoryItem>?>(replay = 1)

    private val refreshError = CollectiblesError.Api(IllegalStateException("moralis"))
    private val errorSnackbar = SnackbarMessage(message = resourceReference(R.string.common_something_went_wrong))

    private var model: CollectiblesInventoryModel? = null

    /**
     * The screen collecting [CollectiblesInventoryModel.uiState], as Compose does while it is shown. `advanceUntilIdle`
     * skips work left only in `backgroundScope`, so stopping and restarting this collection needs `runCurrent`.
     */
    private var screen: Job? = null

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            analyticsEventHandler,
            observeInventoryUseCase,
            searchInventoryUseCase,
            refreshInventoryUseCase,
            router,
            messageSender,
            clock,
        )
        ticks.value = NOW
        every { clock.ticks() } returns ticks
        every { clock.now() } answers { ticks.value }
        every { observeInventoryUseCase(WALLET_ID, CollectibleInventoryListType.WITH_BUYBACK) } returns buybackSource
        every {
            observeInventoryUseCase(WALLET_ID, CollectibleInventoryListType.WITHOUT_BUYBACK)
        } returns collectionSource
        coEvery { refreshInventoryUseCase(WALLET_ID) } returns Unit.right()
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
        screen = null
    }

    @Test
    fun `GIVEN inventory not loaded yet WHEN model created THEN buyback tab shows loading`() = runTest {
        // Act
        val state = createModel().uiState.value

        // Assert
        assertThat(state.content).isEqualTo(ContentUM.Loading)
        assertThat(state.tabs.toSnapshots()).containsExactly(
            TabSnapshot(id = "Buyback", counter = null, isSelected = true),
            TabSnapshot(id = "Collection", counter = null, isSelected = false),
        ).inOrder()
        assertThat(state.isSearchShown).isFalse()
    }

    @Test
    fun `GIVEN buyback cards WHEN loaded THEN buyback tab shows its info and cards`() = runTest {
        // Arrange
        emitInventory(
            buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)),
            collection = listOf(createItem(nftAddress = "nft_2"), createItem(nftAddress = "nft_3")),
        )

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.contentKey).isEqualTo("Buyback")
        assertThat(state.itemsSnapshot()).containsExactly(buybackInfo, "nft_1").inOrder()
        assertThat(state.tabs.toSnapshots()).containsExactly(
            TabSnapshot(id = "Buyback", counter = stringReference("1"), isSelected = true),
            TabSnapshot(id = "Collection", counter = stringReference("2"), isSelected = false),
        ).inOrder()
        assertThat(state.isSearchShown).isTrue()
    }

    @Test
    fun `GIVEN empty inventory WHEN loaded THEN buyback tab shows empty message and search is hidden`() = runTest {
        // Arrange
        emitInventory(buyback = emptyList())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.content).isEqualTo(
            ContentUM.Empty(message = resourceReference(R.string.collectibles_inventory_buyback_empty)),
        )
        assertThat(state.isSearchShown).isFalse()
    }

    @Test
    fun `GIVEN inventory failed to load WHEN loaded THEN error state without reload progress`() = runTest {
        // Arrange
        coEvery { refreshInventoryUseCase(WALLET_ID) } returns refreshError.left()
        emitInventory(buyback = null, collection = null)

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val content = model.uiState.value.content as ContentUM.Error
        assertThat(content.message).isEqualTo(resourceReference(R.string.collectibles_inventory_load_error))
        assertThat(content.isReloading).isFalse()
    }

    @Test
    fun `GIVEN collection cards WHEN collection tab clicked THEN collection is shown without buyback info`() = runTest {
        // Arrange
        emitInventory(collection = listOf(createItem(nftAddress = "nft_2")))
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.tab(CollectiblesInventoryTab.Collection).onClick()
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.contentKey).isEqualTo("Collection")
        assertThat(state.itemsSnapshot()).containsExactly("nft_2")
        assertThat(state.tabs.toSnapshots().map { it.isSelected }).containsExactly(false, true).inOrder()
    }

    @Test
    fun `GIVEN empty collection WHEN collection tab clicked THEN collection empty message is shown`() = runTest {
        // Arrange
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.tab(CollectiblesInventoryTab.Collection).onClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.content).isEqualTo(
            ContentUM.Empty(message = resourceReference(R.string.collectibles_inventory_collection_empty)),
        )
    }

    @Test
    fun `GIVEN card on screen WHEN card clicked THEN owned nft details are opened`() = runTest {
        // Arrange
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))
        val model = createModel()
        advanceUntilIdle()

        // Act
        val card = model.uiState.value.cards().single()
        card.onClick()

        // Assert
        verify(exactly = 1) {
            router.push(
                CollectiblesRoute.NftDetails(
                    nftAddress = "nft_1",
                    ownership = CollectibleNftOwnership.Owned,
                ),
            )
        }
    }

    @Test
    fun `GIVEN cards on tab WHEN initial refresh runs THEN pull to refresh indicator shows until it ends`() = runTest {
        // Arrange
        val refresh = CompletableDeferred<Either<CollectiblesError, Unit>>()
        stubRefreshes(refresh)
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))

        // Act
        val model = createModel()
        advanceUntilIdle()
        val isRefreshingDuringRefresh = model.uiState.value.isRefreshing
        refresh.complete(Unit.right())
        advanceUntilIdle()

        // Assert
        assertThat(isRefreshingDuringRefresh).isTrue()
        assertThat(model.uiState.value.isRefreshing).isFalse()
        coVerify(exactly = 1) { refreshInventoryUseCase(WALLET_ID) }
    }

    @Test
    fun `GIVEN no cards on tab WHEN initial refresh runs THEN tab shows loading without pull to refresh indicator`() = runTest {
        // Arrange
        val refresh = CompletableDeferred<Either<CollectiblesError, Unit>>()
        stubRefreshes(refresh)
        emitInventory(buyback = emptyList(), collection = listOf(createItem(nftAddress = "nft_2")))

        // Act
        val model = createModel()
        advanceUntilIdle()
        val stateDuringRefresh = model.uiState.value
        refresh.complete(Unit.right())
        advanceUntilIdle()

        // Assert
        assertThat(stateDuringRefresh.content).isEqualTo(ContentUM.Loading)
        assertThat(stateDuringRefresh.isRefreshing).isFalse()
        assertThat(model.uiState.value.content).isEqualTo(
            ContentUM.Empty(message = resourceReference(R.string.collectibles_inventory_buyback_empty)),
        )
    }

    @Test
    fun `GIVEN no cards on tab WHEN pull to refresh THEN pull to refresh indicator shows over empty message`() =
        runTest {
            // Arrange
            val pull = CompletableDeferred<Either<CollectiblesError, Unit>>()
            stubRefreshes(CompletableDeferred(Unit.right()), pull)
            emitInventory(buyback = emptyList())
            val model = createModel()
            advanceUntilIdle()

            // Act
            model.onRefresh()
            advanceUntilIdle()

            // Assert
            val state = model.uiState.value
            assertThat(state.isRefreshing).isTrue()
            assertThat(state.content).isEqualTo(
                ContentUM.Empty(message = resourceReference(R.string.collectibles_inventory_buyback_empty)),
            )
        }

    @Test
    fun `GIVEN nothing cached WHEN initial refresh fails THEN error state without pull to refresh indicator`() =
        runTest {
            // Arrange
            val refresh = CompletableDeferred<Either<CollectiblesError, Unit>>()
            stubRefreshes(refresh)
            emitInventory(buyback = null, collection = null)
            val model = createModel()
            advanceUntilIdle()
            val shown = mutableListOf<CollectiblesInventoryUM>()
            backgroundScope.launch { model.uiState.collect { shown += it } }

            // Act
            refresh.complete(refreshError.left())
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.content).isInstanceOf(ContentUM.Error::class.java)
            assertThat(shown.filter { it.content is ContentUM.Error }.map { it.isRefreshing }).doesNotContain(true)
        }

    @Test
    fun `GIVEN error state WHEN reload clicked THEN reload button shows progress until cards load`() = runTest {
        // Arrange
        val reload = CompletableDeferred<Either<CollectiblesError, Unit>>()
        stubRefreshes(CompletableDeferred(refreshError.left()), reload)
        emitInventory(buyback = null, collection = null)
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.errorContent().onReloadClick()
        advanceUntilIdle()
        val stateDuringReload = model.uiState.value
        reload.complete(Unit.right())
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))
        advanceUntilIdle()

        // Assert
        assertThat(model.errorContent(stateDuringReload).isReloading).isTrue()
        assertThat(stateDuringReload.isRefreshing).isFalse()
        assertThat(model.uiState.value.content).isInstanceOf(ContentUM.Items::class.java)
        coVerify(exactly = 2) { refreshInventoryUseCase(WALLET_ID) }
    }

    @Test
    fun `GIVEN refresh in progress WHEN pull to refresh and reload requested THEN no overlapping refresh starts`() =
        runTest {
            // Arrange
            stubRefreshes(CompletableDeferred(refreshError.left()), CompletableDeferred())
            emitInventory(buyback = null, collection = null)
            val model = createModel()
            advanceUntilIdle()

            // Act
            model.onRefresh()
            model.errorContent().onReloadClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { refreshInventoryUseCase(WALLET_ID) }
            assertThat(model.uiState.value.isRefreshing).isTrue()
            assertThat(model.errorContent().isReloading).isFalse()
        }

    @Test
    fun `GIVEN previous refresh finished WHEN pull to refresh THEN a new refresh starts`() = runTest {
        // Arrange
        emitInventory(buyback = emptyList())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onRefresh()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { refreshInventoryUseCase(WALLET_ID) }
        assertThat(model.uiState.value.isRefreshing).isFalse()
    }

    @Test
    fun `GIVEN no cards on screen WHEN refresh fails THEN no snackbar repeats the error state`() = runTest {
        // Arrange
        coEvery { refreshInventoryUseCase(WALLET_ID) } returns refreshError.left()
        emitInventory(buyback = null, collection = null)

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN cards on screen WHEN pull to refresh fails THEN a snackbar tells about it`() = runTest {
        // Arrange
        coEvery { refreshInventoryUseCase(WALLET_ID) } returnsMany listOf(Unit.right(), refreshError.left())
        emitInventory(collection = listOf(createItem(nftAddress = "nft_1")))
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onRefresh()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { messageSender.send(errorSnackbar) }
    }

    @Test
    fun `GIVEN empty inventory on screen WHEN pull to refresh fails THEN a snackbar tells about it`() = runTest {
        // Arrange
        coEvery { refreshInventoryUseCase(WALLET_ID) } returnsMany listOf(Unit.right(), refreshError.left())
        emitInventory(buyback = emptyList())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onRefresh()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { messageSender.send(errorSnackbar) }
    }

    @Test
    fun `GIVEN cards on screen WHEN refresh succeeds THEN no snackbar is shown`() = runTest {
        // Arrange
        emitInventory(collection = listOf(createItem(nftAddress = "nft_1")))
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onRefresh()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN query typed WHEN search is active THEN search results replace the tab content`() = runTest {
        // Arrange
        every { searchInventoryUseCase(WALLET_ID, "") } returns flowOf(emptyList())
        every { searchInventoryUseCase(WALLET_ID, "unown") } returns flowOf(listOf(createItem(nftAddress = "nft_2")))
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.search.onActiveChange(true)
        model.uiState.value.search.onQueryChange("unown")
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.isSearchMode).isTrue()
        assertThat(state.contentKey).isEqualTo("search")
        assertThat(state.search.query).isEqualTo("unown")
        assertThat(state.itemsSnapshot()).containsExactly("nft_2")
    }

    @Test
    fun `GIVEN nothing found WHEN search is active THEN search empty message is shown`() = runTest {
        // Arrange
        every { searchInventoryUseCase(WALLET_ID, any()) } returns flowOf(emptyList())
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.search.onQueryChange("charizard")
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.content).isEqualTo(
            ContentUM.Empty(message = resourceReference(R.string.collectibles_main_search_empty)),
        )
    }

    @Test
    fun `GIVEN search open WHEN search closed THEN query is cleared and the tab content returns`() = runTest {
        // Arrange
        every { searchInventoryUseCase(WALLET_ID, any()) } returns flowOf(emptyList())
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))
        val model = createModel()
        advanceUntilIdle()
        model.uiState.value.search.onActiveChange(true)
        model.uiState.value.search.onQueryChange("charizard")
        advanceUntilIdle()

        // Act
        val search = model.uiState.value.search
        search.onCloseClick?.invoke()
        advanceUntilIdle()

        // Assert
        val state = model.uiState.value
        assertThat(state.isSearchMode).isFalse()
        assertThat(state.search.query).isEmpty()
        assertThat(state.search.isActive).isFalse()
        assertThat(state.contentKey).isEqualTo("Buyback")
        assertThat(state.itemsSnapshot()).containsExactly(buybackInfo, "nft_1").inOrder()
    }

    @Test
    fun `GIVEN search open WHEN system back THEN search is closed and the screen stays`() = runTest {
        // Arrange
        every { searchInventoryUseCase(WALLET_ID, any()) } returns flowOf(emptyList())
        val model = createModel()
        advanceUntilIdle()
        model.uiState.value.search.onActiveChange(true)
        advanceUntilIdle()

        // Act
        model.onBack()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isSearchMode).isFalse()
        verify(exactly = 0) { router.pop(any()) }
    }

    @Test
    fun `GIVEN search closed WHEN system back THEN the screen is closed`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onBack()

        // Assert
        verify(exactly = 1) { router.pop(any()) }
    }

    @Test
    fun `GIVEN inventory still loading WHEN collection tab clicked THEN collection tab is selected`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.tab(CollectiblesInventoryTab.Collection).onClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.tab(CollectiblesInventoryTab.Collection).isSelected).isTrue()
        assertThat(model.uiState.value.content).isInstanceOf(ContentUM.Loading::class.java)
    }

    @Test
    fun `GIVEN first refresh fails before loaded cards are shown WHEN they arrive THEN a snackbar tells about it`() =
        runTest {
            // Arrange
            coEvery { refreshInventoryUseCase(WALLET_ID) } returns refreshError.left()
            createModel()
            advanceUntilIdle()

            // Act
            emitInventory(collection = listOf(createItem(nftAddress = "nft_1")))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(errorSnackbar) }
        }

    @Test
    fun `GIVEN a buyback card WHEN time passes its expiry THEN its timer shows expired`() = runTest {
        // Arrange
        emitInventory(
            buyback = listOf(createItem(nftAddress = "nft_1", buybackExpiresAt = NOW.plusSeconds(45 * 60))),
        )
        val model = createModel()
        advanceUntilIdle()
        val cardBefore = model.uiState.value.cards().single()

        // Act
        ticks.value = NOW.plusSeconds(46 * 60)
        advanceUntilIdle()

        // Assert
        assertThat(cardBefore.timeLeft).isEqualTo(
            resourceReference(id = R.string.collectibles_inventory_timer_minutes, formatArgs = wrappedList(45L)),
        )
        val cardAfter = model.uiState.value.cards().single()
        assertThat(cardAfter.timeLeft).isEqualTo(resourceReference(R.string.collectibles_inventory_timer_expired))
    }

    @Test
    fun `GIVEN cards on screen WHEN screen stops collecting THEN inventory and clock are not collected`() = runTest {
        // Arrange
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))
        createModel()
        advanceUntilIdle()

        // Act
        screen?.cancel()
        runCurrent()

        // Assert
        assertThat(buybackSource.subscriptionCount.value).isEqualTo(0)
        assertThat(collectionSource.subscriptionCount.value).isEqualTo(0)
        assertThat(ticks.subscriptionCount.value).isEqualTo(0)
    }

    @Test
    fun `GIVEN cards shown before WHEN screen collects again THEN cards are shown without loading`() = runTest {
        // Arrange
        emitInventory(buyback = listOf(createItem(nftAddress = "nft_1", hasBuyback = true)))
        val model = createModel()
        advanceUntilIdle()
        screen?.cancel()
        runCurrent()
        val shown = mutableListOf<CollectiblesInventoryUM>()

        // Act
        backgroundScope.launch { model.uiState.collect { shown += it } }
        runCurrent()

        // Assert
        assertThat(shown).isNotEmpty()
        assertThat(shown.map { it.content }).doesNotContain(ContentUM.Loading)
        assertThat(shown.last().cards().map { it.id }).containsExactly("nft_1")
    }

    @Test
    fun `GIVEN the inventory screen WHEN model created THEN inventory screen opened is sent`() = runTest {
        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.InventoryScreenOpened()) }
    }

    @Test
    fun `GIVEN the buyback tab selected WHEN collection tab clicked THEN collection tab chosen is sent`() = runTest {
        // Arrange
        emitInventory()
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.tab(CollectiblesInventoryTab.Collection).onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CollectiblesAnalyticsEvent.InventoryTabChosen(CollectiblesAnalyticsEvent.InventoryTab.Collection),
            )
        }
    }

    @Test
    fun `GIVEN the collection tab selected WHEN buyback tab clicked THEN buyback tab chosen is sent`() = runTest {
        // Arrange
        emitInventory()
        val model = createModel()
        advanceUntilIdle()
        model.uiState.value.tab(CollectiblesInventoryTab.Collection).onClick()
        advanceUntilIdle()

        // Act
        model.uiState.value.tab(CollectiblesInventoryTab.Buyback).onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CollectiblesAnalyticsEvent.InventoryTabChosen(CollectiblesAnalyticsEvent.InventoryTab.Buyback),
            )
        }
    }

    @Test
    fun `GIVEN the buyback tab selected WHEN buyback tab clicked again THEN no tab chosen is sent`() = runTest {
        // Arrange
        emitInventory()
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.tab(CollectiblesInventoryTab.Buyback).onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) {
            analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.InventoryTabChosen })
        }
    }

    private fun emitInventory(
        buyback: List<CollectibleInventoryItem>? = emptyList(),
        collection: List<CollectibleInventoryItem>? = emptyList(),
    ) {
        buybackSource.tryEmit(buyback)
        collectionSource.tryEmit(collection)
    }

    private fun stubRefreshes(vararg results: CompletableDeferred<Either<CollectiblesError, Unit>>) {
        var call = 0
        coEvery { refreshInventoryUseCase(WALLET_ID) } coAnswers { results[call++].await() }
    }

    private fun TestScope.createModel() = CollectiblesInventoryModel(
        analyticsEventHandler = analyticsEventHandler,
        paramsContainer = MutableParamsContainer(CollectiblesInventoryComponent.Params(userWalletId = WALLET_ID)),
        observeInventoryUseCase = observeInventoryUseCase,
        searchInventoryUseCase = searchInventoryUseCase,
        refreshInventoryUseCase = refreshInventoryUseCase,
        router = router,
        messageSender = messageSender,
        clock = clock,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    ).also { model ->
        this@CollectiblesInventoryModelTest.model = model
        screen = backgroundScope.launch { model.uiState.collect() }
    }

    private fun createItem(nftAddress: String, hasBuyback: Boolean = false, buybackExpiresAt: Instant? = null) =
        CollectibleInventoryItem(
            nft = CollectibleNft(
                nftAddress = nftAddress,
                type = CollectibleNft.Type.CARD,
                name = "2002 Pokemon Neo Destiny Unown T",
                description = null,
                cardName = null,
                serialNumber = null,
                year = null,
                set = null,
                grade = null,
                insuredValue = null,
                rarity = null,
                images = createImages(),
            ),
            buybackOffer = if (hasBuyback || buybackExpiresAt != null) {
                CollectibleBuybackOffer(amount = BigDecimal.TEN, expiresAt = buybackExpiresAt)
            } else {
                null
            },
        )

    private fun CollectiblesInventoryModel.errorContent(state: CollectiblesInventoryUM = uiState.value) =
        state.content as ContentUM.Error

    private fun CollectiblesInventoryUM.tab(tab: CollectiblesInventoryTab) =
        tabs.filterIsInstance<TangemTabItemUM.Content>().single { it.id == tab.name }

    private fun CollectiblesInventoryUM.cards() = (content as ContentUM.Items).items.filterIsInstance<ItemUM.Card>()

    /** Cards carry click lambdas, so they are compared by id; info items are compared as they are. */
    private fun CollectiblesInventoryUM.itemsSnapshot(): List<Any> = (content as ContentUM.Items).items.map { item ->
        when (item) {
            is ItemUM.Card -> item.id
            is ItemUM.Info -> item
        }
    }

    private fun List<TangemTabItemUM>.toSnapshots() = filterIsInstance<TangemTabItemUM.Content>().map { tab ->
        TabSnapshot(id = tab.id, counter = tab.counter, isSelected = tab.isSelected)
    }

    private data class TabSnapshot(val id: String, val counter: TextReference?, val isSelected: Boolean)

    private companion object {
        val WALLET_ID = UserWalletId("011")
        val NOW: Instant = Instant.parse("2026-11-20T10:00:00Z")
        val buybackInfo = ItemUM.Info(text = resourceReference(R.string.collectibles_inventory_buyback_description))
    }
}