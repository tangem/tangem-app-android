package com.tangem.features.polymarket.impl.crypto.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Route
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceSeries
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketCryptoPricesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.createPredictionRegionAccess
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.crypto.PolymarketCryptoEventComponent
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoEventUM
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketCryptoEventModelTest {

    private val getEvent: GetPolymarketEventUseCase = mockk()
    private val observePrices: ObservePolymarketCryptoPricesUseCase = mockk {
        every { this@mockk(any(), any()) } returns MutableStateFlow(PolymarketCryptoPriceSeries())
    }
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase = mockk {
        every { this@mockk(any()) } returns MutableStateFlow(emptyMap<String, PolymarketLiveQuote>())
    }
    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)

    private val clockFormat = object : PolymarketCryptoClockFormat {
        override fun clock(atMillis: Long, nowMillis: Long) = "at $atMillis"
        override fun day(atMillis: Long) = "day $atMillis"
        override fun seconds(atMillis: Long) = "seconds $atMillis"
    }

    @Test
    fun `GIVEN Up or Down event WHEN the model is created THEN the event is on screen`() = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1, title = "Bitcoin Up or Down").right()

        // Act
        val model = createModel(this)
        runCurrent()

        // Assert
        val content = model.uiState.value as PolymarketCryptoEventUM.Content
        assertThat(content.title to content.categoryLabel).isEqualTo(
            stringReference("Bitcoin Up or Down") to stringReference("Crypto"),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN the event cannot be read WHEN retry is tapped THEN the error gives way to the event`() = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns PolymarketEventError.Network.left()
        val model = createModel(this)
        advanceTimeBy(RETRY_DELAY_MILLIS)
        runCurrent()
        val failed = model.uiState.value
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()

        // Act
        model.onRetryClick()
        runCurrent()

        // Assert
        assertThat(failed).isEqualTo(PolymarketCryptoEventUM.Error)
        assertThat(model.uiState.value).isInstanceOf(PolymarketCryptoEventUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN the event is not Up or Down WHEN the screen is in front THEN the ordinary screen takes its route`() =
        runTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns createPolymarketEvent(id = "w1").right()
            val transform = slot<(List<Route>) -> List<Route>>()
            every { router.navigate(capture(transform), any()) } returns Unit
            val model = createModel(this)
            runCurrent()
            val route = PolymarketRoute.EventDetails("w1", WALLET, categoryLabel = "Crypto", isCryptoUpDown = true)
            val order = PolymarketRoute.PlacePrediction(WALLET, "w1", "market", "asset")

            // Act
            verify(exactly = 0) { router.navigate(any(), any()) }
            model.onResume()
            runCurrent()

            // Assert
            assertThat(transform.captured(listOf(route))).containsExactly(route.copy(isCryptoUpDown = false))
            assertThat(transform.captured(listOf(route, order))).containsExactly(route, order).inOrder()
            assertThat(model.uiState.value).isEqualTo(PolymarketCryptoEventUM.Loading)
            model.onDestroy()
        }

    @Test
    fun `GIVEN the screen in front before the answer WHEN the event proves not Up or Down THEN it is handed over`() =
        runTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } coAnswers {
                delay(ANSWER_DELAY_MILLIS)
                createPolymarketEvent(id = "w1").right()
            }
            val transform = slot<(List<Route>) -> List<Route>>()
            every { router.navigate(capture(transform), any()) } returns Unit
            val model = createModel(this)
            val route = PolymarketRoute.EventDetails("w1", WALLET, isCryptoUpDown = true)

            // Act
            model.onResume()
            runCurrent()
            verify(exactly = 0) { router.navigate(any(), any()) }
            advanceTimeBy(ANSWER_DELAY_MILLIS)
            runCurrent()

            // Assert
            assertThat(transform.captured(listOf(route))).containsExactly(route.copy(isCryptoUpDown = false))
            model.onDestroy()
        }

    @ParameterizedTest
    @CsvSource("1,up-2", "2,up-1")
    fun `GIVEN buttons drawn earlier WHEN one is tapped after its window ended or left THEN no order opens`(
        loadedInWindow: Int,
        tappedAssetId: String,
    ) = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()
        val model = createModel(this, startMillis = duringCryptoWindow(loadedInWindow))
        runCurrent()

        // Act
        model.onOutcomeClick(assetId = tappedAssetId)

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN another window chosen WHEN an outcome is tapped THEN the order opens for the window on screen`() =
        runTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()
            coEvery { getEvent(WALLET, "w2") } returns createCryptoEvent(index = 2).right()
            val model = createModel(this)
            model.onResume()
            runCurrent()
            val tabs = (model.uiState.value as PolymarketCryptoEventUM.Content).tabs
            (tabs[1] as TangemTabItemUM.Content).onClick()
            runCurrent()

            // Act
            model.onOutcomeClick(assetId = "down-2")

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = WALLET,
                        eventId = "w2",
                        marketId = "market-2",
                        assetId = "down-2",
                    ),
                    any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a blocked region WHEN an outcome is tapped THEN the restriction is explained AND no order opens`() =
        runTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()
            val model = createModel(this, createPredictionRegionAccess(isBlocked = true))
            runCurrent()

            // Act
            model.onOutcomeClick(assetId = "up-1")

            // Assert
            verify(exactly = 1) { messageSender.send(any<ModalMessage>()) }
            verify(exactly = 0) { router.push(any(), any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN refreshes keep failing WHEN the screen is in front THEN outdated data is reported once`() = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()
        val model = createModel(this)
        runCurrent()
        coEvery { getEvent(WALLET, "w1") } returns PolymarketEventError.Network.left()

        // Act
        model.onResume()
        advanceTimeBy(3 * POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        verify(exactly = 1) {
            messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
        }
        assertThat(model.uiState.value).isInstanceOf(PolymarketCryptoEventUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN content WHEN read more, the source and back are tapped THEN each does its own`() = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()
        val model = createModel(this)
        runCurrent()

        // Act
        model.onReadMoreClick()
        model.onResolutionSourceClick(url = "https://source")
        model.onBackClick()

        // Assert
        assertThat((model.uiState.value as PolymarketCryptoEventUM.Content).isDescriptionExpanded).isTrue()
        verify(exactly = 1) { urlOpener.openUrl("https://source") }
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    private fun createModel(
        testScope: TestScope,
        regionAccess: PredictionRegionAccess = createPredictionRegionAccess(),
        startMillis: Long = duringCryptoWindow(1),
    ) = PolymarketCryptoEventModel(
        paramsContainer = MutableParamsContainer(
            value = PolymarketCryptoEventComponent.Params(eventId = "w1", userWalletId = WALLET, categoryLabel = "Crypto"),
        ),
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        getEvent = getEvent,
        observePrices = observePrices,
        observeQuotes = observeQuotes,
        clock = { startMillis + testScope.testScheduler.currentTime },
        clockFormat = clockFormat,
        router = router,
        messageSender = messageSender,
        regionAccess = regionAccess,
        urlOpener = urlOpener,
    )

    private companion object {
        val WALLET = UserWalletId("011")
        const val RETRY_DELAY_MILLIS = 2_000L
        const val POLL_INTERVAL_MILLIS = 10_000L
        const val ANSWER_DELAY_MILLIS = 1_000L
    }
}