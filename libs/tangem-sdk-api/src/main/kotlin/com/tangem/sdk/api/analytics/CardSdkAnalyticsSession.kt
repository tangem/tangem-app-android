package com.tangem.sdk.api.analytics

import androidx.annotation.MainThread
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.Screen
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CardSdkAnalyticsSession @Inject constructor(
    private val appScope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private var active: Session? = null

    val source: ScreensSources?
        @MainThread get() = active?.source

    @MainThread
    fun <T> wrap(source: ScreensSources?, onFinished: (T) -> Unit): (T) -> Unit {
        val session = start(source) ?: return onFinished
        return { result ->
            finish(session)
            onFinished(result)
        }
    }

    @MainThread
    fun onEvent(event: CardSdkAnalyticsEvent) {
        if (event is CardSdkAnalyticsEvent.ScreenOpened && event.screen == Screen.AlreadyActivated) {
            active?.source = ScreensSources.ExistingWallet
        }
    }

    private fun start(source: ScreensSources?): Session? =
        if (active == null) Session(source).also { active = it } else null

    private fun finish(session: Session) {
        appScope.launch(dispatchers.main) {
            if (active === session) active = null
        }
    }

    private class Session(var source: ScreensSources?)
}