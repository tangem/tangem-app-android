package com.tangem.features.polymarket.impl.category.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter
import com.tangem.domain.polymarket.model.PolymarketEventsBatch
import com.tangem.domain.polymarket.model.PolymarketEventsBatchAction
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsBatchingContext
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.domain.polymarket.model.PolymarketEventsUpdateRequest
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.domain.polymarket.usecase.GetPolymarketEventsBatchFlowUseCase
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.usecase.ObservePolymarketSportsStateUseCase
import com.tangem.features.polymarket.impl.category.PolymarketCategoryComponent
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.createSoccerMatchTeams
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedFooterUM
import com.tangem.features.polymarket.impl.fasttrading.PolymarketFastTradingActivationComponent.Action as ActivationAction
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBanner
import com.tangem.features.polymarket.impl.fasttrading.banner.FakeFastTradingBanner
import com.tangem.features.polymarket.impl.fasttrading.banner.ui.PolymarketFastTradingBannerUM
import com.tangem.features.polymarket.impl.navigation.PolymarketEventKind
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.pagination.Batch
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchListState
import com.tangem.pagination.BatchUpdateResult
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedContentUM
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.crypto.model.duringCryptoWindow
import kotlinx.coroutines.test.currentTime
import org.junit.jupiter.params.provider.ValueSource
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketCategoryModelTest {

    private val router: Router = mockk(relaxed = true)
    private val messages: UiMessageSender = mockk(relaxed = true)
    private val region: PredictionRegionAccess = mockk {
        every { isRestricted } returns false
        coEvery { refresh() } returns Unit
    }
    private val getEvents: GetPolymarketEventsBatchFlowUseCase = mockk()
    private val observeSports: ObservePolymarketSportsStateUseCase = mockk {
        every { this@mockk.invoke(any(), any()) } returns flowOf(PolymarketSportsState(emptyMap()))
    }
    private val fakeFastTradingBanner = FakeFastTradingBanner()
    private val fastTradingBanner = fakeFastTradingBanner.banner
    private val feeds = mutableListOf<Feed>()
    private var model: PolymarketCategoryModel? = null
    private val walletId = UserWalletId("011")
    private val games = PolymarketCategoryFilter.Games
    private val props = PolymarketCategoryFilter.Props
    private val period5m = PolymarketCategoryFilter.CryptoPeriod.FiveMinutes

    @AfterEach
    fun destroy() {
        model?.onDestroy()
    }

    @Test
    fun `GIVEN server filter order and unknown filter WHEN opened THEN first known filter is selected`() = runTest {
        // Arrange
        val parent = category().copy(filters = listOf(PolymarketCategoryFilter.Unknown("future"), props, games))

        // Act
        val model = createModel(parent = parent)
        runCurrent()

        // Assert
        assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(6, props))
        assertThat(model.uiState.value.filters.map { it.id }).containsExactly("props", "games").inOrder()
        assertThat(model.uiState.value.subcategories.single { it.isSelected }.id).isEqualTo(6)
        assertThat(feeds.single().actions).containsExactly(BatchAction.Reload(PolymarketEventsListConfig(6, props)))
    }

    @Test
    fun `GIVEN Questions selected WHEN child changes THEN filter resets or disappears according to child filters`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        model.clickFilter("props")
        runCurrent()

        // Act
        model.uiState.value.subcategories.single { it.id == 14 }.onClick()
        runCurrent()
        assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(14, games))
        model.uiState.value.subcategories.single { it.id == 16 }.onClick()
        runCurrent()

        // Assert
        assertThat(model.uiState.value.filters).isEmpty()
        assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(16))
        assertThat(feeds.last().actions).containsExactly(BatchAction.Reload(PolymarketEventsListConfig(16)))
    }

    @Test
    fun `GIVEN visited filters WHEN switching back THEN page one reloads and repeated tap is ignored`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        model.clickFilter("props")
        runCurrent()

        // Act
        model.clickFilter("games")
        runCurrent()
        model.clickFilter("games")
        runCurrent()

        // Assert
        assertThat(feeds).hasSize(3)
        assertThat(feeds.map { it.scope.coroutineContext[Job]?.isActive }).containsExactly(false, false, true).inOrder()
        assertThat(feeds.last().actions).containsExactly(BatchAction.Reload(PolymarketEventsListConfig(6, games)))
    }

    @Test
    fun `GIVEN loaded child event WHEN event and outcome tapped THEN routes preserve wallet and selected category`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        model.uiState.value.subcategories.single { it.id == 14 }.onClick()
        runCurrent()
        feeds.last().load("soccer", eventType = "soccer", teams = createSoccerMatchTeams())
        runCurrent()
        val card = model.cards().single()
        val event = createPolymarketEvent(id = "soccer")
        val market = event.markets.first()

        // Act
        card.onClick()
        card.rows.first().outcomes.first().onClick()

        // Assert
        val expectedEvent = PredictionsAnalytics.EventProperties.from(
            createPolymarketEvent(id = "soccer").copy(eventType = "soccer"),
        )
        verify {
            router.push(
                PolymarketRoute.EventDetails(
                    "soccer",
                    walletId,
                    categoryLabel = "soccer",
                    analyticsOrigin = PredictionsAnalytics.Origin.categoryScreen(PredictionsAnalytics.Category.Unknown),
                    analyticsEvent = expectedEvent,
                    kind = PolymarketEventKind.Match(PolymarketMatchSport.SOCCER),
                ),
            )
            router.push(
                PolymarketRoute.PlacePrediction(
                    walletId,
                    "soccer",
                    market.id,
                    market.outcomes.first().assetId,
                    orderOrigin = PredictionsAnalytics.Origin.categoryScreen(PredictionsAnalytics.Category.Unknown),
                    analyticsEvent = expectedEvent,
                ),
            )
        }
    }

    @Test
    fun `GIVEN top level category with icon and selected subcategory WHEN event and outcome tapped THEN routes carry top level analytics category`() =
        runTest {
            // Arrange
            val parent = category().copy(icon = PolymarketCategoryIcon.SPORTS)
            val model = createModel(parent = parent)
            runCurrent()
            model.uiState.value.subcategories.single { it.id == 14 }.onClick()
            runCurrent()
            feeds.last().load("soccer")
            runCurrent()
            val card = model.cards().single()
            val event = createPolymarketEvent(id = "soccer")
            val market = event.markets.first()

            // Act
            card.onClick()
            card.rows.first().outcomes.first().onClick()

            // Assert
            val expectedOrigin = PredictionsAnalytics.Origin.categoryScreen(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS),
            )
            val expectedEvent = PredictionsAnalytics.EventProperties.from(event)
            verify {
                router.push(
                    PolymarketRoute.EventDetails(
                        eventId = "soccer",
                        userWalletId = walletId,
                        categoryLabel = "soccer",
                        analyticsOrigin = expectedOrigin,
                        analyticsEvent = expectedEvent,
                        kind = PolymarketEventKind.Event,
                    ),
                )
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = walletId,
                        eventId = "soccer",
                        marketId = market.id,
                        assetId = market.outcomes.first().assetId,
                        orderOrigin = expectedOrigin,
                        analyticsEvent = expectedEvent,
                    ),
                )
            }
        }

    @Test
    fun `GIVEN restricted region WHEN outcome tapped THEN warning replaces order navigation`() = runTest {
        // Arrange
        every { region.isRestricted } returns true
        val model = createModel()
        runCurrent()
        feeds.single().load("match")
        runCurrent()

        // Act
        model.cards().single().rows.first().outcomes.first().onClick()

        // Assert
        verify(exactly = 1) { messages.send(any()) }
        verify(exactly = 0) { router.push(any<PolymarketRoute.PlacePrediction>()) }
    }

    @Test
    fun `GIVEN loaded cards WHEN refreshing THEN old cards stay until the new first page replaces them`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        feeds.single().load("old")
        runCurrent()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()
        assertThat(model.cards().map { it.id }).containsExactly("old")
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isTrue()
        feeds.last().load("new")
        runCurrent()

        // Assert
        assertThat(model.cards().map { it.id }).containsExactly("new")
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        assertThat(feeds.first().scope.coroutineContext[Job]?.isActive).isFalse()
    }

    @Test
    fun `GIVEN refresh failure WHEN request ends THEN existing cards stay with a retry footer`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        feeds.single().load("old")
        runCurrent()
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Act
        feeds.last().state.value = BatchListState(
            emptyList(), PaginationStatus.InitialLoadingError(IllegalStateException("offline")),
        )
        runCurrent()

        // Assert
        assertThat(model.cards().map { it.id }).containsExactly("old")
        assertThat((model.uiState.value.content as PolymarketFeedContentUM.Content).footer)
            .isInstanceOf(PolymarketFeedFooterUM.Error::class.java)
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        assertThat(feeds.last().scope.coroutineContext[Job]?.isActive).isFalse()
    }

    @Test
    fun `GIVEN pending refresh WHEN filter changes THEN late old response cannot replace the selected feed`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        feeds.single().load("old")
        runCurrent()
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()
        val refresh = feeds.last()

        // Act
        model.clickFilter("props")
        runCurrent()
        refresh.load("late-games")
        feeds.last().load("question")
        runCurrent()

        // Assert
        assertThat(model.cards().map { it.id }).containsExactly("question")
        assertThat(model.uiState.value.selection.filter).isEqualTo(props)
        assertThat(refresh.scope.coroutineContext[Job]?.isActive).isFalse()
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
    }

    @Test
    fun `GIVEN category lifecycle WHEN resumed paused and destroyed THEN live lifecycle and feed scope follow it`() = runTest {
        // Arrange
        val resumed = slot<Flow<Boolean>>()
        every { observeSports(any(), capture(resumed)) } returns flowOf(PolymarketSportsState(emptyMap()))
        val model = createModel()
        runCurrent()
        val states = mutableListOf<Boolean>()
        resumed.captured.onEach { states += it }.launchIn(backgroundScope)
        runCurrent()

        // Act
        model.onResume()
        runCurrent()
        model.onPause()
        runCurrent()
        model.onDestroy()
        runCurrent()

        // Assert
        assertThat(states).containsExactly(false, true, false).inOrder()
        assertThat(feeds.single().scope.coroutineContext[Job]?.isActive).isFalse()
    }

    @Test
    fun `GIVEN refresh retry from footer WHEN filter changes THEN retry request scope is cancelled too`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        feeds.single().load("old")
        runCurrent()
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()
        feeds.last().state.value = BatchListState(
            emptyList(), PaginationStatus.InitialLoadingError(IllegalStateException("offline")),
        )
        runCurrent()
        val footer = (model.uiState.value.content as PolymarketFeedContentUM.Content).footer
        (footer as PolymarketFeedFooterUM.Error).onRetryClick()
        runCurrent()
        val retry = feeds.last()

        // Act
        model.clickFilter("props")
        runCurrent()
        feeds.last().load("question")
        runCurrent()

        // Assert
        assertThat(retry.scope.coroutineContext[Job]?.isActive).isFalse()
        assertThat(model.cards().map { it.id }).containsExactly("question")
    }

    @Test
    fun `GIVEN a resumed category WHEN the source emits a banner THEN it is shown and hidden with the source`() =
        runTest {
            // Arrange
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            fastTradingBanner.value = PolymarketFastTradingBanner.Extend(daysLeft = 3)
            runCurrent()
            val shown = model.uiState.value.fastTradingBanner
            fastTradingBanner.value = null
            runCurrent()

            // Assert
            assertThat(shown).isInstanceOf(PolymarketFastTradingBannerUM.Extend::class.java)
            assertThat((shown as PolymarketFastTradingBannerUM.Extend).daysLeft).isEqualTo(3)
            assertThat(model.uiState.value.fastTradingBanner).isNull()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a category WHEN resumed THEN the banner is observed without unknown signers and refreshed`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 1) { fakeFastTradingBanner.observe(walletId, any(), includesUnknownSigners = false) }
        coVerify(exactly = 1) { fakeFastTradingBanner.refresh(walletId) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the source reports unknown signers WHEN observed THEN the category shows no banner`() = runTest {
        // Arrange
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        fastTradingBanner.value = PolymarketFastTradingBanner.UnknownSigners
        runCurrent()

        // Assert
        assertThat(model.uiState.value.fastTradingBanner).isNull()
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("bannerActivationActions")
    fun `GIVEN a shown banner WHEN action clicked THEN the activation screen opens with its action`(
        banner: PolymarketFastTradingBanner,
        action: ActivationAction,
    ) = runTest {
        // Arrange
        val model = createModel()
        model.onResume()
        fastTradingBanner.value = banner
        runCurrent()

        // Act
        model.uiState.value.fastTradingBanner!!.onActionClick()

        // Assert
        verify(exactly = 1) { router.push(PolymarketRoute.FastTradingActivation(walletId, action), any()) }
        verify(exactly = 0) { messages.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a shown banner WHEN close clicked THEN the banner is dismissed for the wallet`() = runTest {
        // Arrange
        val model = createModel()
        model.onResume()
        fastTradingBanner.value = PolymarketFastTradingBanner.Activate
        runCurrent()

        // Act
        (model.uiState.value.fastTradingBanner as PolymarketFastTradingBannerUM.Activate).onCloseClick()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { fakeFastTradingBanner.dismiss(walletId, PolymarketFastTradingBanner.Activate) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN an observed banner WHEN paused THEN the subscription is cancelled until resumed`() = runTest {
        // Arrange
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        model.onPause()
        runCurrent()
        val pausedSubscribers = fastTradingBanner.subscriptionCount.value
        model.onResume()
        runCurrent()

        // Assert
        assertThat(pausedSubscribers).isEqualTo(0)
        assertThat(fastTradingBanner.subscriptionCount.value).isEqualTo(1)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a category WHEN pulled to refresh THEN the fast trading banner source is refreshed`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        coVerify(exactly = 1) { fakeFastTradingBanner.refresh(walletId) }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN a crypto window in the feed WHEN loaded THEN it is a window card only with the crypto toggle on`(
        isCryptoUpDownEnabled: Boolean,
    ) = runTest {
        // Arrange
        val model = createModel(isCryptoUpDownEnabled = isCryptoUpDownEnabled)
        runCurrent()

        // Act
        feeds.single().load(createCryptoEvent(index = 1))
        runCurrent()

        // Assert
        val card = model.cards().single()
        assertThat(card.cryptoWindow != null).isEqualTo(isCryptoUpDownEnabled)
        assertThat(card.rows.isEmpty()).isEqualTo(isCryptoUpDownEnabled)
    }

    @Test
    fun `GIVEN Crypto and the crypto toggle on WHEN opened THEN there is no All tab and the first period is asked`() =
        runTest {
            // Act
            val model = createModel(parent = crypto(), isCryptoUpDownEnabled = true)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(27, 28, 30).inOrder()
            assertThat(model.uiState.value.subcategories.single { it.isSelected }.id).isEqualTo(27)
            assertThat(model.uiState.value.filters.map { it.id }).containsExactly("5m", "15m", "daily").inOrder()
            assertThat(model.uiState.value.filters.map { (it as TangemTabItemUM.Content).label }).containsExactly(
                resourceReference(R.string.prediction_filter_5m),
                resourceReference(R.string.prediction_filter_15m),
                resourceReference(R.string.prediction_filter_daily),
            ).inOrder()
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(27, period5m))
            assertThat(feeds.single().actions).containsExactly(BatchAction.Reload(PolymarketEventsListConfig(27, period5m)))
        }

    @Test
    fun `GIVEN Crypto opened on a subcategory WHEN periods and subcategories change THEN the feed follows them`() =
        runTest {
            // Arrange
            val model = createModel(parent = crypto(), subcategoryId = 28, isCryptoUpDownEnabled = true)
            runCurrent()
            val opened = model.uiState.value.selection

            // Act
            model.clickFilter("future")
            runCurrent()
            val afterPeriod = model.uiState.value.selection
            model.uiState.value.subcategories.single { it.id == 30 }.onClick()
            runCurrent()
            val withoutPeriods = model.uiState.value
            model.uiState.value.subcategories.single { it.id == 27 }.onClick()
            runCurrent()

            // Assert
            assertThat(opened).isEqualTo(PolymarketEventsListConfig(28, PolymarketCategoryFilter.CryptoPeriod.Today))
            assertThat(afterPeriod)
                .isEqualTo(PolymarketEventsListConfig(28, PolymarketCategoryFilter.CryptoPeriod.Future))
            assertThat(withoutPeriods.filters).isEmpty()
            assertThat(withoutPeriods.selection).isEqualTo(PolymarketEventsListConfig(30))
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(27, period5m))
        }

    @Test
    fun `GIVEN Crypto and the crypto toggle off WHEN opened THEN All is selected and no period is offered or asked`() =
        runTest {
            // Act
            val model = createModel(parent = crypto(), isCryptoUpDownEnabled = false)
            runCurrent()
            model.uiState.value.subcategories.single { it.id == 27 }.onClick()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(9, 27, 28, 30).inOrder()
            assertThat(model.uiState.value.filters).isEmpty()
            assertThat(feeds.map { it.actions.single() }).containsExactly(
                BatchAction.Reload(PolymarketEventsListConfig(9)),
                BatchAction.Reload(PolymarketEventsListConfig(27)),
            ).inOrder()
        }

    @Test
    fun `GIVEN Sports and the crypto toggle on WHEN opened THEN All stays and an unknown subcategory is ignored`() =
        runTest {
            // Act
            val model = createModel(subcategoryId = 99, isCryptoUpDownEnabled = true)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(6, 14, 16).inOrder()
            assertThat(model.uiState.value.subcategories.single { it.isSelected }.id).isEqualTo(6)
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(6, games))
        }

    @Test
    fun `GIVEN Sports with a valid subcategory WHEN opened THEN that subcategory and its first filter are selected`() =
        runTest {
            // Act
            val model = createModel(subcategoryId = 14)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(6, 14, 16).inOrder()
            assertThat(model.uiState.value.subcategories.single { it.isSelected }.id).isEqualTo(14)
            assertThat(model.uiState.value.filters.map { it.id }).containsExactly("games", "props").inOrder()
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(14, games))
            assertThat(feeds.single().actions).containsExactly(BatchAction.Reload(PolymarketEventsListConfig(14, games)))
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN phase two in the opposite state WHEN a live game is in the feed THEN its score card follows sports alone`(
        isSportsEnabled: Boolean,
    ) = runTest {
        // Arrange
        val home = PolymarketTeam("Warriors", "gsw", null, null, "home")
        val away = PolymarketTeam("Detroit Lions", "det", "Lions", null, "away")
        val match = createPolymarketEvent(
            markets = listOf(
                createPolymarketMarket(
                    outcomes = listOf(
                        createPolymarketOutcome(assetId = "away", title = "Lions", probability = BigDecimal("0.4")),
                        createPolymarketOutcome(assetId = "home", title = "Warriors", probability = BigDecimal("0.6")),
                    ),
                ),
            ),
        ).copy(gameId = "11", teams = listOf(away, home))
        val game = PolymarketSportsState.Game(
            gameId = "11", score = PolymarketSportsState.Score(2, 1), period = "Q3", isLive = true, isEnded = false,
            home = PolymarketSportsState.Team(home, 1), away = PolymarketSportsState.Team(away, 0), isStale = false,
        )
        every { observeSports(any(), any()) } returns flowOf(PolymarketSportsState(mapOf(match.id to game)))
        val model = createModel(isPhaseTwoEnabled = !isSportsEnabled, isSportsEnabled = isSportsEnabled)
        runCurrent()

        // Act
        feeds.single().load(match)
        runCurrent()

        // Assert
        assertThat(model.cards().single().sports != null).isEqualTo(isSportsEnabled)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN phase two in the opposite state WHEN a feed is loaded THEN live scores follow the sports toggle alone`(
        isSportsEnabled: Boolean,
    ) = runTest {
        // Act
        createModel(
            parent = crypto(),
            isPhaseTwoEnabled = !isSportsEnabled,
            isSportsEnabled = isSportsEnabled,
            isCryptoUpDownEnabled = true,
        )
        runCurrent()

        // Assert
        verify(exactly = if (isSportsEnabled) 1 else 0) { observeSports.invoke(any(), any()) }
    }

    @Test
    fun `GIVEN Crypto opened on a subcategory it does not have WHEN opened THEN the first one is selected`() = runTest {
        // Act
        val model = createModel(parent = crypto(), subcategoryId = 99, isCryptoUpDownEnabled = true)
        runCurrent()

        // Assert
        assertThat(model.uiState.value.subcategories.single { it.isSelected }.id).isEqualTo(27)
        assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(27, period5m))
    }

    @Test
    fun `GIVEN a selected Crypto subcategory WHEN it is tapped again THEN the feed is not asked again`() = runTest {
        // Arrange
        val model = createModel(parent = crypto(), isCryptoUpDownEnabled = true)
        runCurrent()

        // Act
        model.uiState.value.subcategories.single { it.id == 27 }.onClick()
        runCurrent()

        // Assert
        assertThat(feeds).hasSize(1)
        assertThat(feeds.single().actions).containsExactly(BatchAction.Reload(PolymarketEventsListConfig(27, period5m)))
    }

    private fun crypto() = PolymarketCategory(
        id = 9,
        label = "Crypto",
        icon = PolymarketCategoryIcon.CRYPTO,
        subcategories = listOf(
            PolymarketCategory(
                id = 27,
                label = "Up/Down",
                icon = null,
                filters = listOf(
                    period5m,
                    PolymarketCategoryFilter.CryptoPeriod.FifteenMinutes,
                    PolymarketCategoryFilter.Unknown("weekly"),
                    PolymarketCategoryFilter.CryptoPeriod.Daily,
                ),
            ),
            PolymarketCategory(
                id = 28,
                label = "Above/Below",
                icon = null,
                filters = listOf(PolymarketCategoryFilter.CryptoPeriod.Today, PolymarketCategoryFilter.CryptoPeriod.Future),
            ),
            PolymarketCategory(id = 30, label = "Hit Price", icon = null),
        ),
    )

    private fun PolymarketCategoryModel.clickFilter(id: String) {
        (uiState.value.filters.single { it.id == id } as TangemTabItemUM.Content).onClick()
    }

    private fun PolymarketCategoryModel.cards() = (uiState.value.content as PolymarketFeedContentUM.Content).events

    private fun TestScope.createModel(
        parent: PolymarketCategory = category(),
        subcategoryId: Int? = null,
        isPhaseTwoEnabled: Boolean = true,
        isSportsEnabled: Boolean = isPhaseTwoEnabled,
        isCryptoUpDownEnabled: Boolean = false,
    ): PolymarketCategoryModel {
        every { getEvents(any(), any(), any()) } answers {
            val context = secondArg<PolymarketEventsBatchingContext>()
            val feed = Feed(context.coroutineScope)
            feeds += feed
            context.actionsFlow.onEach { feed.actions += it }.launchIn(context.coroutineScope)
            feed.batches
        }
        return PolymarketCategoryModel(
            paramsContainer = MutableParamsContainer(
                PolymarketCategoryComponent.Params(walletId, parent, subcategoryId),
            ),
            router = router,
            messageSender = messages,
            regionAccess = region,
            fastTradingBannerFactory = fakeFastTradingBanner.factory(createTestingCoroutineDispatcherProvider()),
            getEvents = getEvents,
            observeSports = observeSports,
            observeQuotes = mockk(),
            featureToggles = mockk {
                every { this@mockk.isPolymarketPhaseTwoEnabled } returns isPhaseTwoEnabled
                every { this@mockk.isPolymarketSportsEnabled } returns isSportsEnabled
                every { this@mockk.isPolymarketCryptoUpDownEnabled } returns isCryptoUpDownEnabled
            },
            serverClock = { duringCryptoWindow(index = 1) + currentTime },
            dispatchers = createTestingCoroutineDispatcherProvider(),
        ).also { model = it }
    }

    private fun category() = PolymarketCategory(
        id = 6,
        label = "Sports",
        icon = null,
        filters = listOf(games, props),
        subcategories = listOf(
            PolymarketCategory(id = 14, label = "soccer", icon = null, filters = listOf(games, props)),
            PolymarketCategory(id = 16, label = "basketball", icon = null, filters = listOf(games)),
        ),
    )

    private class Feed(val scope: CoroutineScope) {
        val actions = mutableListOf<PolymarketEventsBatchAction>()
        val state = MutableStateFlow(
            BatchListState<Int, PolymarketEventsBatch>(emptyList(), PaginationStatus.InitialLoading),
        )
        val batches = object : PolymarketEventsBatchFlow {
            override val state = this@Feed.state
            override val updateResults =
                MutableSharedFlow<Pair<PolymarketEventsUpdateRequest, BatchUpdateResult<Int, PolymarketEventsBatch>>>()
        }

        fun load(id: String, eventType: String? = null, teams: List<PolymarketTeam>? = null) {
            load(createPolymarketEvent(id = id).copy(eventType = eventType, teams = teams))
        }

        fun load(event: PolymarketEvent) {
            state.value = BatchListState(
                listOf(Batch(0, PolymarketEventsBatch(listOf(event), requestCursor = null))),
                PaginationStatus.EndOfPagination,
            )
        }
    }

    private companion object {

        @JvmStatic
        fun bannerActivationActions() = listOf(
            Arguments.of(PolymarketFastTradingBanner.Activate, ActivationAction.Activate),
            Arguments.of(
                PolymarketFastTradingBanner.Reactivate(PolymarketSessionKeyOperationRequest.Reactivate),
                ActivationAction.Reactivate(PolymarketSessionKeyOperationRequest.Reactivate),
            ),
            Arguments.of(
                PolymarketFastTradingBanner.Reactivate(PolymarketSessionKeyOperationRequest.Activate),
                ActivationAction.Reactivate(PolymarketSessionKeyOperationRequest.Activate),
            ),
            Arguments.of(PolymarketFastTradingBanner.Extend(daysLeft = 12), ActivationAction.Extend),
        )
    }
}