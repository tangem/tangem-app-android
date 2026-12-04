package com.tangem.features.introduction.impl.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.features.introduction.IntroductionComponent
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.store.features.adoffer.api.AdOfferService
import com.tangem.store.features.adoffer.api.AdOfferUM
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class IntroductionAdOfferTest {

    private val adOfferService: AdOfferService = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk()
    private val sentEvents = mutableListOf<AnalyticsEvent>()
    private val readyOffer = MutableStateFlow<AdOfferUM?>(null)
    private val screenChanges = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var isScreenFree = false

    @BeforeEach
    fun resetMocks() {
        clearMocks(adOfferService, analyticsEventHandler)
        sentEvents.clear()
        readyOffer.value = null
        screenChanges.resetReplayCache()
        isScreenFree = false
        every { analyticsEventHandler.send(capture(sentEvents)) } just runs
        every { adOfferService.startScreenOffer() } returns null
        every { adOfferService.readyOffer } returns readyOffer
        every { adOfferService.claimStartScreenOffer(any()) } returns true
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN how the screen opens WHEN it gets free THEN only a launch screen keeps and reports its offer`(
        model: OpeningModel,
    ) = runTest {
        // Arrange
        every { adOfferService.startScreenOffer() } returns model.serviceOffer
        val adOffer = showWhenScreenFree(params = model.params)

        // Act
        setScreenFree(isFree = true)

        // Assert
        assertThat(adOffer.offer.value).isEqualTo(model.expectedOffer)
        assertThat(sentEvents).isEqualTo(model.expectedEvents)
    }

    private fun provideTestModels() = listOf(
        OpeningModel(
            name = "launch",
            params = LAUNCH,
            serviceOffer = OFFER,
            expectedOffer = OFFER,
            expectedEvents = listOf(IntroductionProcess.OfferShown(offerKey = OFFER.key)),
        ),
        OpeningModel(name = "launch without an offer", params = LAUNCH, serviceOffer = null, expectedOffer = null),
        OpeningModel(name = "card tap launch", params = CARD_TAP_LAUNCH, serviceOffer = OFFER, expectedOffer = null),
        OpeningModel(
            name = "last wallet forgotten",
            params = LAST_WALLET_FORGOTTEN,
            serviceOffer = OFFER,
            expectedOffer = null,
        ),
    )

    @ParameterizedTest
    @MethodSource("provideSwapModels")
    fun `GIVEN how the screen opens WHEN an offer gets ready on it THEN only a launch screen swaps it in`(
        model: SwapModel,
    ) = runTest {
        // Arrange
        val adOffer = showWhenScreenFree(params = model.params)
        setScreenFree(isFree = true)

        // Act
        readyOffer.value = OFFER
        runCurrent()

        // Assert
        assertThat(adOffer.offer.value).isEqualTo(model.expectedOffer)
        assertThat(sentEvents).isEqualTo(model.expectedEvents)
    }

    private fun provideSwapModels() = listOf(
        SwapModel(
            name = "launch",
            params = LAUNCH,
            expectedOffer = OFFER,
            expectedEvents = listOf(IntroductionProcess.OfferShown(offerKey = OFFER.key)),
        ),
        SwapModel(name = "card tap launch", params = CARD_TAP_LAUNCH, expectedOffer = null),
        SwapModel(name = "last wallet forgotten", params = LAST_WALLET_FORGOTTEN, expectedOffer = null),
    )

    @Test
    fun `GIVEN the screen opened with the offer WHEN it is not free yet THEN the offer is neither taken nor reported`() =
        runTest {
            // Arrange
            every { adOfferService.startScreenOffer() } returns OFFER
            val adOffer = showWhenScreenFree()

            // Act
            setScreenFree(isFree = false)

            // Assert
            assertThat(adOffer.offer.value).isEqualTo(OFFER)
            verify(exactly = 0) { adOfferService.claimStartScreenOffer(any()) }
            assertThat(sentEvents).isEmpty()
        }

    @Test
    fun `GIVEN offer shown earlier in this process WHEN the recreated screen gets free THEN it stays unreported`() =
        runTest {
            // Arrange
            every { adOfferService.startScreenOffer() } returns OFFER
            every { adOfferService.claimStartScreenOffer(OFFER.key) } returns false
            val adOffer = showWhenScreenFree()

            // Act
            setScreenFree(isFree = true)

            // Assert
            assertThat(adOffer.offer.value).isEqualTo(OFFER)
            assertThat(sentEvents).isEmpty()
        }

    @Test
    fun `GIVEN the opening offer dropped for a newer key WHEN the screen gets free THEN the newer one swaps in`() =
        runTest {
            // Arrange
            every { adOfferService.startScreenOffer() } returnsMany listOf(OFFER, null)
            every { adOfferService.claimStartScreenOffer(OFFER.key) } returns false
            val adOffer = showWhenScreenFree()
            setScreenFree(isFree = true)
            val offerOnceFree = adOffer.offer.value

            // Act
            readyOffer.value = OTHER_OFFER
            runCurrent()

            // Assert
            assertThat(offerOnceFree).isNull()
            assertThat(adOffer.offer.value).isEqualTo(OTHER_OFFER)
            assertThat(sentEvents).containsExactly(IntroductionProcess.OfferShown(offerKey = OTHER_OFFER.key))
        }

    @Test
    fun `GIVEN a busy screen WHEN the offer gets ready THEN it swaps in only once the screen is free`() = runTest {
        // Arrange
        val adOffer = showWhenScreenFree()
        readyOffer.value = OFFER
        setScreenFree(isFree = false)
        val offerWhileBusy = adOffer.offer.value

        // Act
        setScreenFree(isFree = true)

        // Assert
        assertThat(offerWhileBusy).isNull()
        assertThat(adOffer.offer.value).isEqualTo(OFFER)
        assertThat(sentEvents).containsExactly(IntroductionProcess.OfferShown(offerKey = OFFER.key))
    }

    @Test
    fun `GIVEN a ready offer dropped while the screen was busy WHEN it gets free THEN only the newer offer swaps in`() =
        runTest {
            // Arrange
            val adOffer = showWhenScreenFree()
            setScreenFree(isFree = true)
            setScreenFree(isFree = false)
            readyOffer.value = OFFER
            runCurrent()
            readyOffer.value = null
            runCurrent()
            readyOffer.value = OTHER_OFFER
            runCurrent()

            // Act
            setScreenFree(isFree = true)

            // Assert
            assertThat(adOffer.offer.value).isEqualTo(OTHER_OFFER)
            verify(exactly = 0) { adOfferService.claimStartScreenOffer(OFFER.key) }
            assertThat(sentEvents).containsExactly(IntroductionProcess.OfferShown(offerKey = OTHER_OFFER.key))
        }

    @Test
    fun `GIVEN the offer taken elsewhere WHEN it gets ready on a free screen THEN the video stays`() = runTest {
        // Arrange
        every { adOfferService.claimStartScreenOffer(OFFER.key) } returns false
        val adOffer = showWhenScreenFree()
        setScreenFree(isFree = true)

        // Act
        readyOffer.value = OFFER
        runCurrent()

        // Assert
        assertThat(adOffer.offer.value).isNull()
        assertThat(sentEvents).isEmpty()
    }

    @Test
    fun `GIVEN free before Screen Opened is reported WHEN it is reported THEN Offer Shown follows`() = runTest {
        // Arrange
        every { adOfferService.startScreenOffer() } returns OFFER
        val screenOpenedReport = CompletableDeferred<Unit>()
        showWhenScreenFree(awaitScreenOpenedReport = { screenOpenedReport.await() })
        setScreenFree(isFree = true)
        val sentBeforeReport = sentEvents.toList()

        // Act
        screenOpenedReport.complete(Unit)
        runCurrent()

        // Assert
        assertThat(sentBeforeReport).isEmpty()
        assertThat(sentEvents).containsExactly(IntroductionProcess.OfferShown(offerKey = OFFER.key))
    }

    @Test
    fun `GIVEN Offer Shown pending WHEN the screen scope is cancelled THEN it is still sent`() = runTest {
        // Arrange
        every { adOfferService.startScreenOffer() } returns OFFER
        val screenScope = CoroutineScope(coroutineContext + Job(parent = coroutineContext[Job]))
        val screenOpenedReport = CompletableDeferred<Unit>()
        showWhenScreenFree(scope = screenScope, awaitScreenOpenedReport = { screenOpenedReport.await() })
        setScreenFree(isFree = true)

        // Act
        screenScope.cancel()
        screenOpenedReport.complete(Unit)
        runCurrent()

        // Assert
        assertThat(sentEvents).containsExactly(IntroductionProcess.OfferShown(offerKey = OFFER.key))
    }

    private fun TestScope.showWhenScreenFree(
        params: IntroductionComponent.Params = LAUNCH,
        scope: CoroutineScope = backgroundScope,
        awaitScreenOpenedReport: suspend () -> Unit = {},
    ): IntroductionAdOffer {
        val adOffer = IntroductionAdOffer(
            params = params,
            adOfferService = adOfferService,
            analyticsEventHandler = analyticsEventHandler,
            awaitScreenOpenedReport = awaitScreenOpenedReport,
        )
        scope.launch { adOffer.showWhenScreenFree(screenChanges = screenChanges, isScreenFree = { isScreenFree }) }
        runCurrent()
        return adOffer
    }

    private fun TestScope.setScreenFree(isFree: Boolean) {
        isScreenFree = isFree
        screenChanges.tryEmit(Unit)
        runCurrent()
    }

    data class OpeningModel(
        val name: String,
        val params: IntroductionComponent.Params,
        val serviceOffer: AdOfferUM?,
        val expectedOffer: AdOfferUM?,
        val expectedEvents: List<AnalyticsEvent> = emptyList(),
    ) {
        override fun toString(): String = name
    }

    data class SwapModel(
        val name: String,
        val params: IntroductionComponent.Params,
        val expectedOffer: AdOfferUM?,
        val expectedEvents: List<AnalyticsEvent> = emptyList(),
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val LAUNCH = IntroductionComponent.Params(launchMode = InitScreenLaunchMode.Standard)
        val CARD_TAP_LAUNCH = IntroductionComponent.Params(launchMode = InitScreenLaunchMode.WithCardScan)
        val LAST_WALLET_FORGOTTEN = IntroductionComponent.Params(
            launchMode = InitScreenLaunchMode.Standard,
            entryReason = IntroductionFeatureEntry.EntryReason.LastWalletForgotten,
        )
        val OFFER = AdOfferUM(
            key = "offer_tron_swap",
            title = "Send USDT without TRX",
            subtitle = "The Tron fee is taken from your USDT",
            disclaimer = null,
            image = mockk(),
        )
        val OTHER_OFFER = OFFER.copy(key = "offer_yield_mode", title = "Earn on your USDT")
    }
}