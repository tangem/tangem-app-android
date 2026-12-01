package com.tangem.features.introduction.impl.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.features.introduction.IntroductionComponent
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.store.features.adoffer.api.AdOfferService
import com.tangem.store.features.adoffer.api.AdOfferUM
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens the screen with the ad offer in place of the video when one is ready at launch. */
internal class IntroductionAdOffer(
    params: IntroductionComponent.Params,
    adOfferService: AdOfferService,
    private val scope: CoroutineScope,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val awaitScreenOpenedReport: suspend () -> Unit,
) {

    val offer: AdOfferUM?

    private var unreportedOfferKey: String?

    init {
        val isLaunch = params.launchMode == InitScreenLaunchMode.Standard &&
            params.entryReason == IntroductionFeatureEntry.EntryReason.Launch
        val startScreenOffer = if (isLaunch) adOfferService.takeStartScreenOffer() else null
        offer = startScreenOffer?.offer
        unreportedOfferKey = startScreenOffer?.takeIf { it.isFirstShow }?.offer?.key
    }

    // The offer counts as shown once the screen is in the foreground, and analytics expects it after Screen Opened
    fun onScreenResumed() {
        val offerKey = unreportedOfferKey ?: return
        unreportedOfferKey = null
        scope.launch {
            withContext(NonCancellable) {
                awaitScreenOpenedReport()
                analyticsEventHandler.send(IntroductionProcess.OfferShown(offerKey = offerKey))
            }
        }
    }
}