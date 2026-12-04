package com.tangem.features.introduction.impl.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.features.introduction.IntroductionComponent
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.store.features.adoffer.api.AdOfferService
import com.tangem.store.features.adoffer.api.AdOfferUM
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal class IntroductionAdOffer(
    params: IntroductionComponent.Params,
    private val adOfferService: AdOfferService,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val awaitScreenOpenedReport: suspend () -> Unit,
) {

    private val isLaunchScreen = params.launchMode == InitScreenLaunchMode.Standard &&
        params.entryReason == IntroductionFeatureEntry.EntryReason.Launch

    val offer: StateFlow<AdOfferUM?>
        field = MutableStateFlow(adOfferService.startScreenOffer().takeIf { isLaunchScreen })

    /**
     * The offer counts as shown only on a free screen in the foreground: the one the screen opened with, or one that
     * gets ready later and takes the place of the video. [isScreenFree] is checked again on every [screenChanges].
     */
    suspend fun showWhenScreenFree(screenChanges: Flow<Unit>, isScreenFree: () -> Boolean) {
        if (!isLaunchScreen) return
        screenChanges.first { isScreenFree() }
        if (keepOpeningOffer()) return

        val swapped = combine(adOfferService.readyOffer, screenChanges) { ready, _ -> ready }
            .filterNotNull()
            .first { ready -> isScreenFree() && adOfferService.claimStartScreenOffer(ready.key) }
        offer.value = swapped
        reportShown(swapped.key)
    }

    private suspend fun keepOpeningOffer(): Boolean {
        val openedWith = offer.value ?: return false
        if (adOfferService.claimStartScreenOffer(openedWith.key)) {
            reportShown(openedWith.key)
            return true
        }
        val isShownBeforeRecreation = adOfferService.startScreenOffer()?.key == openedWith.key
        if (isShownBeforeRecreation) return true
        // The service dropped it while the screen opened in the background
        offer.value = null
        return false
    }

    // The event goes after Screen Opened even if the screen is left
    private suspend fun reportShown(offerKey: String) = withContext(NonCancellable) {
        awaitScreenOpenedReport()
        analyticsEventHandler.send(IntroductionProcess.OfferShown(offerKey = offerKey))
    }
}