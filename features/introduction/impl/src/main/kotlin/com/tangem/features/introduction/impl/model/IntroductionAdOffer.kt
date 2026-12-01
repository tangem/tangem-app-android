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

internal class IntroductionAdOffer(
    params: IntroductionComponent.Params,
    private val adOfferService: AdOfferService,
    private val scope: CoroutineScope,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val awaitScreenOpenedReport: suspend () -> Unit,
) {

    val offer: AdOfferUM? = adOfferService.startScreenOffer().takeIf {
        params.launchMode == InitScreenLaunchMode.Standard &&
            params.entryReason == IntroductionFeatureEntry.EntryReason.Launch
    }

    private var isClaimPending = offer != null

    // The offer counts as shown only in the foreground; the event goes after Screen Opened even if the screen is left
    fun onScreenResumed() {
        val offerKey = offer?.key?.takeIf { isClaimPending } ?: return
        isClaimPending = false
        if (!adOfferService.claimStartScreenOffer(offerKey)) return

        scope.launch {
            withContext(NonCancellable) {
                awaitScreenOpenedReport()
                analyticsEventHandler.send(IntroductionProcess.OfferShown(offerKey = offerKey))
            }
        }
    }
}