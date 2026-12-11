package com.tangem.features.polymarket.impl.fasttrading.banner

import com.tangem.core.navigation.Router
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBanner
import com.tangem.domain.polymarket.usecase.DismissPolymarketFastTradingBannerUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketFastTradingBannerUseCase
import com.tangem.domain.polymarket.usecase.RefreshPolymarketFastTradingUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.fasttrading.PolymarketFastTradingActivationComponent.Action
import com.tangem.features.polymarket.impl.fasttrading.banner.ui.PolymarketFastTradingBannerUM
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

@Suppress("LongParameterList")
internal class PolymarketFastTradingBannerController @AssistedInject constructor(
    @Assisted private val scope: CoroutineScope,
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val router: Router,
    @Assisted private val onUnknownSignersReview: (() -> Unit)?,
    private val dispatchers: CoroutineDispatcherProvider,
    private val observeBanner: ObservePolymarketFastTradingBannerUseCase,
    private val dismissBanner: DismissPolymarketFastTradingBannerUseCase,
    private val refreshFastTrading: RefreshPolymarketFastTradingUseCase,
    private val featureToggles: PolymarketFeatureToggles,
    private val getUserWallet: GetUserWalletUseCase,
) {

    private val rechecks = MutableSharedFlow<Unit>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    ).apply { tryEmit(Unit) }

    private val subscriptionJob = JobHolder()
    private val isHotWallet: Boolean by lazy { getUserWallet(userWalletId).getOrNull()?.isHotWallet == true }

    val banner: StateFlow<PolymarketFastTradingBannerUM?>
        field = MutableStateFlow<PolymarketFastTradingBannerUM?>(null)

    fun subscribe() {
        observe()
            .onEach { value -> banner.value = value?.toUM() }
            .flowOn(dispatchers.default)
            .launchIn(scope)
            .saveIn(subscriptionJob)
    }

    fun resume() {
        rechecks.tryEmit(Unit)
        subscribe()
        scope.launch { refreshIfEnabled() }
    }

    fun pause() {
        subscriptionJob.cancel()
    }

    suspend fun refresh() {
        rechecks.tryEmit(Unit)
        refreshIfEnabled()
    }

    private fun observe() = if (featureToggles.isPolymarketFastOrdersEnabled) {
        observeBanner(
            userWalletId = userWalletId,
            rechecks = rechecks,
            includesUnknownSigners = onUnknownSignersReview != null,
        )
    } else {
        flowOf(null)
    }

    private suspend fun refreshIfEnabled() {
        if (featureToggles.isPolymarketFastOrdersEnabled) refreshFastTrading(userWalletId)
    }

    private fun PolymarketFastTradingBanner.toUM(): PolymarketFastTradingBannerUM? = when (this) {
        PolymarketFastTradingBanner.UnknownSigners -> onUnknownSignersReview?.let { onReview ->
            PolymarketFastTradingBannerUM.UnknownSigners(onActionClick = onReview)
        }
        PolymarketFastTradingBanner.Activate -> PolymarketFastTradingBannerUM.Activate(
            isHotWallet = isHotWallet,
            onActionClick = { openActivation(Action.Activate) },
            onCloseClick = { dismiss(this) },
        )
        is PolymarketFastTradingBanner.Reactivate -> PolymarketFastTradingBannerUM.Reactivate(
            onActionClick = { openActivation(Action.Reactivate(request)) },
            onCloseClick = { dismiss(this) },
        )
        is PolymarketFastTradingBanner.Extend -> PolymarketFastTradingBannerUM.Extend(
            daysLeft = daysLeft,
            isHotWallet = isHotWallet,
            onActionClick = { openActivation(Action.Extend) },
            onCloseClick = { dismiss(this) },
        )
    }

    private fun openActivation(action: Action) {
        router.push(PolymarketRoute.FastTradingActivation(userWalletId = userWalletId, action = action))
    }

    private fun dismiss(banner: PolymarketFastTradingBanner) {
        scope.launch { dismissBanner(userWalletId = userWalletId, banner = banner) }
    }

    @AssistedFactory
    interface Factory {
        fun create(
            scope: CoroutineScope,
            userWalletId: UserWalletId,
            router: Router,
            onUnknownSignersReview: (() -> Unit)?,
        ): PolymarketFastTradingBannerController
    }
}