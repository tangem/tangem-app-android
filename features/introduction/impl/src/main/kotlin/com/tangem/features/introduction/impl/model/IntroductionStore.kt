package com.tangem.features.introduction.impl.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.domain.card.analytics.Shop
import com.tangem.domain.wallets.usecase.GenerateBuyTangemCardLinkUseCase
import com.tangem.domain.wallets.usecase.TangemShopOpener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

internal class IntroductionStore(
    private val scope: CoroutineScope,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val tangemShopOpener: TangemShopOpener,
) {

    /**
     * Armed by the tap rather than by the browser appearing: the link is built asynchronously, and a second tap
     * landing before the browser covers the screen must not open it twice.
     */
    private var isOpen = false

    fun open() {
        if (isOpen) return
        isOpen = true
        analyticsEventHandler.send(IntroductionProcess.ButtonBuyTangem())
        analyticsEventHandler.send(Shop.ScreenOpened())
        scope.launch {
            if (tangemShopOpener.open(GenerateBuyTangemCardLinkUseCase.Source.Welcome)) {
                // In split screen or with no browser nothing pauses this screen, so no resume would release it.
                delay(BROWSER_COVER_TIMEOUT)
            }
            isOpen = false
        }
    }

    fun onScreenResumed() {
        isOpen = false
    }

    companion object {
        val BROWSER_COVER_TIMEOUT = 1.seconds
    }
}