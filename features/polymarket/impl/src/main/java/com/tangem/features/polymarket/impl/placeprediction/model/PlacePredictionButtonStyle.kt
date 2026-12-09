package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.polymarket.model.PredictionOrderSessionKeyWindow
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.usecase.ObservePredictionOrderSessionKeyWindowUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.toKotlinDuration

@Suppress("LongParameterList")
internal class PlacePredictionButtonStyle @AssistedInject constructor(
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val uiState: MutableStateFlow<PlacePredictionUM>,
    @Assisted private val scope: CoroutineScope,
    getUserWalletUseCase: GetUserWalletUseCase,
    private val featureToggles: PolymarketFeatureToggles,
    private val observePredictionOrderSessionKeyWindowUseCase: ObservePredictionOrderSessionKeyWindowUseCase,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private var ownerStyle: PlaceButtonStyleUM? = null

    private var sessionKeyStyle: PlaceButtonStyleUM? = null

    var sessionKeySigning: PreparedSessionKeySigning? = null
        private set

    private var sessionKeyLookup: Job? = null

    private var signingWindowExpiry: Job? = null

    init {
        getUserWalletUseCase(userWalletId)
            .onRight { userWallet ->
                val style = if (userWallet.isHotWallet) PlaceButtonStyleUM.HOLD else PlaceButtonStyleUM.CARD
                ownerStyle = style
                uiState.update { state -> state.copy(placeButtonStyle = style, isSignerKnown = false) }
            }
            .onLeft { uiState.update { state -> state.copy(isSignerKnown = true) } }
    }

    fun checkSessionKey() {
        val ownerStyle = ownerStyle ?: return
        sessionKeyLookup?.cancel()
        sessionKeySigning = null

        if (!featureToggles.isPolymarketFastOrdersEnabled) {
            signingWindowExpiry?.cancel()
            dropSessionKey(ownerStyle)
            applyIfIdle()
            return
        }

        sessionKeyLookup = scope.launch {
            observePredictionOrderSessionKeyWindowUseCase(userWalletId = userWalletId)
                .flowOn(dispatchers.io)
                .collect { window -> applySigningWindow(window = window, ownerStyle = ownerStyle) }
        }
    }

    fun stopSessionKeyChecks() {
        sessionKeyLookup?.cancel()
        sessionKeySigning = null
    }

    private fun applySigningWindow(window: PredictionOrderSessionKeyWindow?, ownerStyle: PlaceButtonStyleUM) {
        signingWindowExpiry?.cancel()
        if (window == null) {
            dropSessionKey(ownerStyle)
            applyIfIdle()
            return
        }
        sessionKeyStyle = PlaceButtonStyleUM.PLAIN
        sessionKeySigning = window.prepared
        applyIfIdle()
        signingWindowExpiry = scope.launch {
            delay(window.window.toKotlinDuration())
            dropSessionKey(ownerStyle)
            applyIfIdle()
        }
    }

    private fun dropSessionKey(ownerStyle: PlaceButtonStyleUM?) {
        sessionKeyStyle = ownerStyle
        sessionKeySigning = null
    }

    fun onSessionKeyLost() {
        signingWindowExpiry?.cancel()
        dropSessionKey(ownerStyle)
    }

    fun onPlacementFailed() {
        if (sessionKeyStyle != PlaceButtonStyleUM.PLAIN || sessionKeyLookup?.isActive != true) return

        sessionKeyStyle = null
        uiState.update { it.copy(isSignerKnown = false) }
        checkSessionKey()
    }

    fun applyIfIdle() {
        val style = sessionKeyStyle ?: return
        uiState.update { state ->
            if (state.submit is SubmitUM.Idle) state.copy(placeButtonStyle = style, isSignerKnown = true) else state
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(
            userWalletId: UserWalletId,
            uiState: MutableStateFlow<PlacePredictionUM>,
            scope: CoroutineScope,
        ): PlacePredictionButtonStyle
    }
}