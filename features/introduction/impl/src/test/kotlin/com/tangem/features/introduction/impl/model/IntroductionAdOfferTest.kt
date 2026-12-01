package com.tangem.features.introduction.impl.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.features.introduction.IntroductionComponent
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.store.features.adoffer.api.AdOfferService
import com.tangem.store.features.adoffer.api.AdOfferUM
import com.tangem.store.features.adoffer.api.StartScreenAdOffer
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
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
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(adOfferService, analyticsEventHandler)
        every { adOfferService.takeStartScreenOffer() } returns StartScreenAdOffer(OFFER, isFirstShow = true)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a ready offer WHEN the screen is created THEN it opens with the offer only at a standard launch`(
        model: OpeningModel,
    ) = runTest {
        // Act
        val adOffer = createAdOffer(params = model.params)

        // Assert
        assertThat(adOffer.offer).isEqualTo(model.expectedOffer)
        verify(exactly = model.expectedTakes) { adOfferService.takeStartScreenOffer() }
    }

    private fun provideTestModels() = listOf(
        OpeningModel(
            name = "launch",
            params = IntroductionComponent.Params(launchMode = InitScreenLaunchMode.Standard),
            expectedOffer = OFFER,
            expectedTakes = 1,
        ),
        OpeningModel(
            name = "card tap launch",
            params = IntroductionComponent.Params(launchMode = InitScreenLaunchMode.WithCardScan),
            expectedOffer = null,
            expectedTakes = 0,
        ),
        OpeningModel(
            name = "last wallet forgotten",
            params = IntroductionComponent.Params(
                launchMode = InitScreenLaunchMode.Standard,
                entryReason = IntroductionFeatureEntry.EntryReason.LastWalletForgotten,
            ),
            expectedOffer = null,
            expectedTakes = 0,
        ),
    )

    @Test
    fun `GIVEN no offer for the start screen WHEN the screen is created THEN it keeps the video`() = runTest {
        // Arrange
        every { adOfferService.takeStartScreenOffer() } returns null

        // Act
        val adOffer = createAdOffer()

        // Assert
        assertThat(adOffer.offer).isNull()
    }

    @Test
    fun `GIVEN offer shown for the first time WHEN the screen resumes twice THEN Offer Shown is sent once`() = runTest {
        // Arrange
        val adOffer = createAdOffer()

        // Act
        adOffer.onScreenResumed()
        adOffer.onScreenResumed()
        runCurrent()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(IntroductionProcess.OfferShown(offerKey = OFFER.key)) }
    }

    @Test
    fun `GIVEN offer shown earlier in this process WHEN the recreated screen resumes THEN Offer Shown is not sent`() =
        runTest {
            // Arrange
            every { adOfferService.takeStartScreenOffer() } returns StartScreenAdOffer(OFFER, isFirstShow = false)
            val adOffer = createAdOffer()

            // Act
            adOffer.onScreenResumed()
            runCurrent()

            // Assert
            assertThat(adOffer.offer).isEqualTo(OFFER)
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

    @Test
    fun `GIVEN Screen Opened not reported yet WHEN the screen resumes THEN Offer Shown waits for it`() = runTest {
        // Arrange
        val screenOpenedReport = CompletableDeferred<Unit>()
        val adOffer = createAdOffer(awaitScreenOpenedReport = { screenOpenedReport.await() })
        adOffer.onScreenResumed()
        runCurrent()
        verify(exactly = 0) { analyticsEventHandler.send(any()) }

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
        params: IntroductionComponent.Params = IntroductionComponent.Params(launchMode = InitScreenLaunchMode.Standard),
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
        val expectedOffer: AdOfferUM?,
        val expectedTakes: Int,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val OFFER = AdOfferUM(
            key = "offer_tron_swap",
            title = "Send USDT without TRX",
            subtitle = "The Tron fee is taken from your USDT",
            disclaimer = null,
            image = mockk(),
        )
    }
}