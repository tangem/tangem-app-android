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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class IntroductionAdOfferTest {

    private val adOfferService: AdOfferService = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk()
    private val sentEvents = mutableListOf<AnalyticsEvent>()

    @BeforeEach
    fun resetMocks() {
        clearMocks(adOfferService, analyticsEventHandler)
        sentEvents.clear()
        every { analyticsEventHandler.send(capture(sentEvents)) } just runs
        every { adOfferService.startScreenOffer() } returns OFFER
        every { adOfferService.claimStartScreenOffer(OFFER.key) } returns true
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN how the screen opens WHEN it is created and resumed THEN only a standard launch shows and reports the offer`(
        model: OpeningModel,
    ) = runTest {
        // Arrange
        every { adOfferService.startScreenOffer() } returns model.serviceOffer

        // Act
        val adOffer = createAdOffer(params = model.params)
        adOffer.onScreenResumed()
        runCurrent()

        // Assert
        assertThat(adOffer.offer).isEqualTo(model.expectedOffer)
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
        OpeningModel(
            name = "card tap launch",
            params = IntroductionComponent.Params(launchMode = InitScreenLaunchMode.WithCardScan),
            serviceOffer = OFFER,
            expectedOffer = null,
        ),
        OpeningModel(
            name = "last wallet forgotten",
            params = IntroductionComponent.Params(
                launchMode = InitScreenLaunchMode.Standard,
                entryReason = IntroductionFeatureEntry.EntryReason.LastWalletForgotten,
            ),
            serviceOffer = OFFER,
            expectedOffer = null,
        ),
    )

    @Test
    fun `GIVEN the screen opened with the offer WHEN not resumed yet THEN the offer is neither taken nor reported`() =
        runTest {
            // Act
            createAdOffer()
            runCurrent()

            // Assert
            verify(exactly = 0) { adOfferService.claimStartScreenOffer(any()) }
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

    @Test
    fun `GIVEN offer shown earlier in this process WHEN the recreated screen resumes THEN it is not reported`() =
        runTest {
            // Arrange
            every { adOfferService.claimStartScreenOffer(OFFER.key) } returns false
            val adOffer = createAdOffer()

            // Act
            adOffer.onScreenResumed()
            runCurrent()

            // Assert
            assertThat(adOffer.offer).isEqualTo(OFFER)
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

    @Test
    fun `GIVEN resumed before Screen Opened WHEN it is reported THEN Offer Shown follows`() = runTest {
        // Arrange
        val screenOpenedReport = CompletableDeferred<Unit>()
        val adOffer = createAdOffer(awaitScreenOpenedReport = { screenOpenedReport.await() })
        adOffer.onScreenResumed()
        runCurrent()

        // Act
        screenOpenedReport.complete(Unit)
        runCurrent()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(IntroductionProcess.OfferShown(offerKey = OFFER.key)) }
    }

    @Test
    fun `GIVEN Offer Shown pending WHEN the screen scope is cancelled THEN it is still sent`() = runTest {
        // Arrange
        val screenScope = CoroutineScope(coroutineContext + Job(parent = coroutineContext[Job]))
        val screenOpenedReport = CompletableDeferred<Unit>()
        val adOffer = createAdOffer(
            scope = screenScope,
            awaitScreenOpenedReport = { screenOpenedReport.await() },
        )
        adOffer.onScreenResumed()
        runCurrent()

        // Act
        screenScope.cancel()
        screenOpenedReport.complete(Unit)
        runCurrent()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(IntroductionProcess.OfferShown(offerKey = OFFER.key)) }
    }

    private fun TestScope.createAdOffer(
        params: IntroductionComponent.Params = LAUNCH,
        scope: CoroutineScope = this,
        awaitScreenOpenedReport: suspend () -> Unit = {},
    ) = IntroductionAdOffer(
        params = params,
        adOfferService = adOfferService,
        scope = scope,
        analyticsEventHandler = analyticsEventHandler,
        awaitScreenOpenedReport = awaitScreenOpenedReport,
    )

    data class OpeningModel(
        val name: String,
        val params: IntroductionComponent.Params,
        val serviceOffer: AdOfferUM?,
        val expectedOffer: AdOfferUM?,
        val expectedEvents: List<AnalyticsEvent> = emptyList(),
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val LAUNCH = IntroductionComponent.Params(launchMode = InitScreenLaunchMode.Standard)
        val OFFER = AdOfferUM(
            key = "offer_tron_swap",
            title = "Send USDT without TRX",
            subtitle = "The Tron fee is taken from your USDT",
            disclaimer = null,
            image = mockk(),
        )
    }
}