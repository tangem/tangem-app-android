package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.usecase.ObservePredictionOrderSessionKeyWindowUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetSignerTransformer
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.transformer.update
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import kotlin.time.toKotlinDuration

internal sealed interface PlacePredictionSigner {

    val style: PlaceButtonStyleUM

    data class Pending(override val style: PlaceButtonStyleUM) : PlacePredictionSigner

    data class Owner(override val style: PlaceButtonStyleUM) : PlacePredictionSigner

    data class SessionKey(val prepared: PreparedSessionKeySigning?, val closesAt: Instant) : PlacePredictionSigner {
        override val style: PlaceButtonStyleUM = PlaceButtonStyleUM.PLAIN
    }
}

@Suppress("LongParameterList")
internal class PlacePredictionSigning @AssistedInject constructor(
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val uiState: MutableStateFlow<PlacePredictionUM>,
    @Assisted private val scope: CoroutineScope,
    getUserWalletUseCase: GetUserWalletUseCase,
    private val featureToggles: PolymarketFeatureToggles,
    private val observePredictionOrderSessionKeyWindowUseCase: ObservePredictionOrderSessionKeyWindowUseCase,
    private val serverClock: PolymarketServerClock,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private val owner: PlacePredictionSigner.Owner? = getUserWalletUseCase(userWalletId).getOrNull()?.let { wallet ->
        val style = if (wallet.isHotWallet) PlaceButtonStyleUM.HOLD else PlaceButtonStyleUM.CARD
        PlacePredictionSigner.Owner(style = style)
    }

    private var signer: PlacePredictionSigner = owner
        ?.let { PlacePredictionSigner.Pending(style = it.style) }
        ?: PlacePredictionSigner.Owner(style = PlaceButtonStyleUM.HOLD)

    val sessionKeySigning: PreparedSessionKeySigning?
        get() = (signer as? PlacePredictionSigner.SessionKey)?.prepared

    private var lookup: Job? = null

    init {
        applySigner()
        uiState.filter { state -> state.submit is SubmitUM.Idle }
            .onEach { applySigner() }
            .launchIn(scope)
    }

    fun start() {
        val last = signer as? PlacePredictionSigner.SessionKey
        if (last != null) signer = last.copy(prepared = null)
        observe(lastWindowClosesAt = last?.closesAt)
    }

    fun stop() {
        lookup?.cancel()
        (signer as? PlacePredictionSigner.SessionKey)?.let { last -> signer = last.copy(prepared = null) }
    }

    fun recheck() {
        val last = signer as? PlacePredictionSigner.SessionKey ?: return
        if (lookup?.isActive != true) return

        set(PlacePredictionSigner.Pending(style = PlaceButtonStyleUM.PLAIN))
        observe(lastWindowClosesAt = last.closesAt)
    }

    fun onSessionKeyLost() {
        set(owner ?: return)
    }

    private fun observe(lastWindowClosesAt: Instant?) {
        val owner = owner ?: return
        lookup?.cancel()
        if (!featureToggles.isPolymarketFastOrdersEnabled) {
            set(owner)
            return
        }
        val untilLastWindowCloses = lastWindowClosesAt?.let { closesAt ->
            Duration.between(Instant.ofEpochMilli(serverClock.nowMillis()), closesAt)
        }
        if (untilLastWindowCloses != null && untilLastWindowCloses <= Duration.ZERO) set(owner)
        lookup = scope.launch {
            val lastWindowClosing = untilLastWindowCloses?.takeIf { it > Duration.ZERO }?.let { remaining ->
                launch {
                    delay(remaining.toKotlinDuration())
                    set(owner)
                }
            }
            observePredictionOrderSessionKeyWindowUseCase(userWalletId = userWalletId)
                .map { window ->
                    window?.let { PlacePredictionSigner.SessionKey(prepared = it.prepared, closesAt = it.closesAt) }
                        ?: owner
                }
                .flowOn(dispatchers.io)
                .collect { signer ->
                    lastWindowClosing?.cancel()
                    set(signer)
                }
        }
    }

    private fun set(signer: PlacePredictionSigner) {
        this.signer = signer
        applySigner()
    }

    private fun applySigner() {
        uiState.update(SetSignerTransformer(signer = signer))
    }

    @AssistedFactory
    interface Factory {
        fun create(
            userWalletId: UserWalletId,
            uiState: MutableStateFlow<PlacePredictionUM>,
            scope: CoroutineScope,
        ): PlacePredictionSigning
    }
}