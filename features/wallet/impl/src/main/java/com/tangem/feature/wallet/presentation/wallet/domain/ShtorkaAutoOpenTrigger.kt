package com.tangem.feature.wallet.presentation.wallet.domain

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.settings.models.ShtorkaAutoOpenState
import com.tangem.domain.settings.repositories.SettingsRepository
import com.tangem.feature.wallet.presentation.wallet.analytics.WalletScreenAnalyticsEvent
import com.tangem.features.wallet.WalletFeatureToggles
import com.tangem.utils.time.CurrentTimeProvider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

@Stable
internal interface ShtorkaAutoOpenController {

    val isShtorkaAutoOpenRequested: StateFlow<Boolean>

    fun onShtorkaReadyChange(isReady: Boolean)

    fun onScreenTouchChange(isTouching: Boolean)

    fun onScreenCoveredChange(isCovered: Boolean)

    fun onShtorkaAutoOpened()

    fun onShtorkaUserRaised()

    fun onShtorkaUsed()
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class ShtorkaAutoOpenTrigger @AssistedInject constructor(
    @Assisted private val scope: CoroutineScope,
    @Assisted isScreenBusy: Flow<Boolean>,
    private val settingsRepository: SettingsRepository,
    private val currentTimeProvider: CurrentTimeProvider,
    private val walletFeatureToggles: WalletFeatureToggles,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : ShtorkaAutoOpenController {

    private val isShtorkaReady = MutableStateFlow(false)
    private val isTouched = MutableStateFlow(false)
    private val isScreenCovered = MutableStateFlow(false)

    override val isShtorkaAutoOpenRequested: StateFlow<Boolean> = isOpenRequested(isScreenBusy)
        .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = false)

    override fun onShtorkaReadyChange(isReady: Boolean) {
        isShtorkaReady.value = isReady
    }

    override fun onScreenTouchChange(isTouching: Boolean) {
        isTouched.value = isTouching
    }

    override fun onScreenCoveredChange(isCovered: Boolean) {
        isScreenCovered.value = isCovered
    }

    override fun onShtorkaAutoOpened() {
        scope.launch {
            settingsRepository.setShtorkaAutoOpenedAt(currentTimeProvider.nowMillis())
            analyticsEventHandler.send(WalletScreenAnalyticsEvent.MarketsScreenAutoOpen())
        }
    }

    override fun onShtorkaUserRaised() {
        scope.launch {
            if (isActive()) settingsRepository.setShtorkaAutoOpenedAt(currentTimeProvider.nowMillis())
        }
    }

    override fun onShtorkaUsed() {
        scope.launch {
            if (isActive()) settingsRepository.disableShtorkaAutoOpen()
        }
    }

    private fun isOpenRequested(isScreenBusy: Flow<Boolean>): Flow<Boolean> {
        if (!walletFeatureToggles.isShtorkaAutoOpenEnabled) return flowOf(false)

        return combine(
            flow = settingsRepository.getShtorkaAutoOpenState(),
            flow2 = isScreenBusy,
            flow3 = isShtorkaReady,
            flow4 = isScreenCovered,
        ) { state, isBusy, isReady, isCovered ->
            state.isDue() && !isBusy && isReady && !isCovered
        }
            .distinctUntilChanged()
            .transformLatest { isArmed ->
                emit(false)
                if (isArmed) {
                    awaitUntouched(OPEN_DELAY)
                    emit(true)
                }
            }
            .distinctUntilChanged()
    }

    // Touches only hold the countdown back: once the shtorka is on its way, a tap on it must not pull it down
    private suspend fun awaitUntouched(duration: Duration) {
        do {
            isTouched.first { isTouching -> !isTouching }
        } while (withTimeoutOrNull(duration) { isTouched.first { isTouching -> isTouching } } != null)
    }

    private suspend fun isActive(): Boolean {
        return walletFeatureToggles.isShtorkaAutoOpenEnabled &&
            !settingsRepository.getShtorkaAutoOpenState().first().isDisabled
    }

    private fun ShtorkaAutoOpenState.isDue(): Boolean {
        if (isDisabled) return false
        val lastOpenedAt = lastOpenedAtMillis ?: return true
        val sinceLastOpen = currentTimeProvider.nowMillis() - lastOpenedAt
        return sinceLastOpen < 0 || sinceLastOpen > REPEAT_INTERVAL.inWholeMilliseconds
    }

    @AssistedFactory
    interface Factory {
        fun create(scope: CoroutineScope, isScreenBusy: Flow<Boolean>): ShtorkaAutoOpenTrigger
    }

    private companion object {
        val OPEN_DELAY = 2.seconds
        val REPEAT_INTERVAL = 7.days
    }
}