package com.tangem.features.introduction.impl.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.OneTimeEventStore
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.domain.card.analytics.IntroductionProcess.ScreenOpened.EntryReason
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.utils.coroutines.runSuspendCatching
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Welcome screen opens once per process as far as analytics is concerned: a viewer coming back from a sheet,
 * a story or an aborted flow gets the screen rebuilt, not reopened. Forgetting the last wallet is a new opening
 * even then.
 */
@Singleton
internal class IntroductionEntryReasonTracker @Inject constructor(
    private val oneTimeEventStore: OneTimeEventStore,
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    private val hasReportedInThisProcess = AtomicBoolean(false)

    suspend fun reportOpening(routeReason: IntroductionFeatureEntry.EntryReason) {
        val entryReason = consume(routeReason) ?: return
        analyticsEventHandler.send(IntroductionProcess.ScreenOpened(entryReason))
    }

    private suspend fun consume(routeReason: IntroductionFeatureEntry.EntryReason): EntryReason? {
        val isFirstInThisProcess = hasReportedInThisProcess.compareAndSet(false, true)
        return when (routeReason) {
            IntroductionFeatureEntry.EntryReason.LastWalletForgotten -> {
                markShown()
                EntryReason.LastWalletForgotten
            }
            IntroductionFeatureEntry.EntryReason.Launch -> when {
                !isFirstInThisProcess -> null
                markShown() -> EntryReason.NoWallets
                else -> EntryReason.FirstLaunch
            }
        }
    }

    /** Records this showing and tells whether the screen had been shown on this installation before. */
    private suspend fun markShown(): Boolean = runSuspendCatching {
        oneTimeEventStore.markSent(eventId = WELCOME_OPENED_EVENT_ID)
    }.getOrDefault(defaultValue = true)

    private companion object {
        const val WELCOME_OPENED_EVENT_ID = "introduction_welcome_opened"
    }
}