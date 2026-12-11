package com.tangem.features.polymarket.impl.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationOutcome
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.usecase.AcknowledgePolymarketSessionKeyOutcomeUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketFastTradingUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOperationUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOutcomeUseCase
import com.tangem.features.polymarket.api.PolymarketComponent
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsWalletContext
import com.tangem.features.polymarket.impl.common.analytics.PredictionsEntrySourceConsumer
import com.tangem.features.polymarket.impl.common.analytics.PredictionsWalletContextActivator
import com.tangem.features.polymarket.impl.common.analytics.toAnalyticsEntrySource
import com.tangem.features.polymarket.impl.fasttrading.PolymarketFastTradingActivationComponent
import com.tangem.features.polymarket.impl.fasttrading.PolymarketOnboardingFastTradingHandover
import com.tangem.features.polymarket.impl.fasttrading.PolymarketPresentedWallets
import com.tangem.features.polymarket.impl.fasttrading.fastTradingActivationFailedMessage
import com.tangem.features.polymarket.impl.fasttrading.model.PolymarketSessionKeyMessagesFactory
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@ModelScoped
@Suppress("LongParameterList")
internal class PolymarketModel @Inject constructor(
    paramsContainer: ParamsContainer,
    featureToggles: PolymarketFeatureToggles,
    private val observeSessionKeyOutcome: ObservePolymarketSessionKeyOutcomeUseCase,
    private val observeSessionKeyOperation: ObservePolymarketSessionKeyOperationUseCase,
    private val acknowledgeSessionKeyOutcome: AcknowledgePolymarketSessionKeyOutcomeUseCase,
    private val observeFastTrading: ObservePolymarketFastTradingUseCase,
    private val onboardingFastTrading: PolymarketOnboardingFastTradingHandover,
    private val presentedWallets: PolymarketPresentedWallets,
    private val analyticsWalletContext: PredictionsAnalyticsWalletContext,
    private val router: Router,
    private val messageSender: UiMessageSender,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model(), PredictionsEntrySourceConsumer, PredictionsWalletContextActivator {

    private val params = paramsContainer.require<PolymarketComponent.Params>()

    /**
     * Initial route of the feature stack — [PolymarketRoute.Entry] decides where the user actually lands, unless
     * the caller asked for Welcome before any wallet is chosen.
     */
    val initialRoute: PolymarketRoute = params.welcomeFirstSource
        ?.let { source -> PolymarketRoute.Welcome(source = source) }
        ?: PolymarketRoute.Entry

    private var pendingEntrySource: PredictionsAnalytics.EntrySource? = params.entrySource.toAnalyticsEntrySource()

    private val settledWalletId = MutableStateFlow<UserWalletId?>(null)
    private val mainWalletId = MutableStateFlow<UserWalletId?>(null)
    private val isVisible = MutableStateFlow(false)

    init {
        if (featureToggles.isPolymarketFastOrdersEnabled) {
            toastSessionKeyOutcomes()
            toastSubmittedOperations()
            reportFailedOnboardingActivations()
            presentSettledWallet()
        }
    }

    override fun onDestroy() {
        analyticsWalletContext.restore()
        presentedWallets.remove(owner = this)
        super.onDestroy()
    }

    override fun activateWalletContext(userWalletId: UserWalletId) {
        analyticsWalletContext.activate(userWalletId)
    }

    override fun consume(): PredictionsAnalytics.EntrySource =
        (pendingEntrySource ?: PredictionsAnalytics.EntrySource.Other).also { pendingEntrySource = null }

    override fun setNext(source: PredictionsAnalytics.EntrySource) {
        pendingEntrySource = source
    }

    private fun presentSettledWallet() {
        combine(settledWalletId, isVisible) { walletId, isVisible -> walletId to isVisible }
            .onEach { (walletId, isVisible) ->
                presentedWallets.update(owner = this, userWalletId = walletId, isShown = isVisible && walletId != null)
            }
            .launchIn(modelScope)
    }

    fun onSettledWalletChanged(userWalletId: UserWalletId?) {
        settledWalletId.value = userWalletId
    }

    fun onMainWalletChanged(userWalletId: UserWalletId?) {
        mainWalletId.value = userWalletId
    }

    fun onVisibilityChanged(isVisible: Boolean) {
        this.isVisible.value = isVisible
    }

    private fun toastSessionKeyOutcomes() {
        observeVisibleWallet { walletId ->
            observeSessionKeyOutcome(walletId).filterNotNull().map { outcome -> walletId to outcome }
        }
            .onEach { (walletId, outcome) -> toast(walletId, outcome) }
            .launchIn(modelScope)
    }

    private fun toastSubmittedOperations() {
        observeVisibleWallet(observeSessionKeyOperation::invoke)
            .filterNotNull()
            .mapNotNull { operation ->
                PolymarketSessionKeyMessagesFactory.create(operation)?.let { operation.id to it }
            }
            .distinctUntilChangedBy { (operationId, _) -> operationId }
            .map { (_, toast) -> toast }
            .onEach(messageSender::send)
            .launchIn(modelScope)
    }

    private fun <T> observeVisibleWallet(observe: (UserWalletId) -> Flow<T>): Flow<T> =
        observeWhileVisible(shownWalletId = settledWalletId, observe = observe)

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> observeWhileVisible(
        shownWalletId: StateFlow<UserWalletId?>,
        observe: (UserWalletId) -> Flow<T>,
    ): Flow<T> = combine(isVisible, shownWalletId) { isVisible, walletId -> walletId.takeIf { isVisible } }
        .flatMapLatest { walletId -> if (walletId == null) emptyFlow() else observe(walletId) }

    private fun toast(userWalletId: UserWalletId, outcome: PolymarketSessionKeyOperationOutcome) {
        if (!acknowledgeSessionKeyOutcome(userWalletId, outcome.id)) return
        val toast = PolymarketSessionKeyMessagesFactory.create(outcome) ?: return

        if (outcome.request is PolymarketSessionKeyOperationRequest.ActivateSigned) {
            onboardingFastTrading.reportFailure(userWalletId)
        } else {
            messageSender.send(toast)
        }
    }

    /** Over the main screen only: at the gate, or under another screen, the failure waits. */
    private fun reportFailedOnboardingActivations() {
        observeWhileVisible(shownWalletId = mainWalletId) { walletId ->
            onboardingFastTrading.observeFailure(walletId)
                .filter { isFailed -> isFailed }
                .onEach { reportFailedOnboardingActivation(walletId) }
        }.launchIn(modelScope)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun reportFailedOnboardingActivation(userWalletId: UserWalletId) {
        val isAuthorized = observeSessionKeyOperation(userWalletId)
            .mapLatest { running -> if (running == null) awaitKeyAuthorizationState(userWalletId) else null }
            .filterNotNull()
            .first()

        // The check takes time: a failure the user is no longer looking at is kept for their return.
        if (!isVisible.value || mainWalletId.value != userWalletId) return

        onboardingFastTrading.acknowledgeFailure(userWalletId)
        if (!isAuthorized) reportActivationFailed(userWalletId)
    }

    private suspend fun awaitKeyAuthorizationState(userWalletId: UserWalletId): Boolean {
        val states = observeFastTrading(userWalletId).map { it.overview.getOrNull()?.assessment?.deviceState }
        val initial = withTimeoutOrNull(FAST_TRADING_STATE_TIMEOUT) { states.first() }

        // A pending key change can block activation even after the local runner is idle.
        val settled = if (initial.isActivationBlocked()) states.first { !it.isActivationBlocked() } else initial
        return when (settled) {
            is PolymarketSessionKeyDeviceState.Active,
            is PolymarketSessionKeyDeviceState.Disabled,
            is PolymarketSessionKeyDeviceState.Enabling,
            -> true
            else -> false
        }
    }

    private fun PolymarketSessionKeyDeviceState?.isActivationBlocked(): Boolean =
        this is PolymarketSessionKeyDeviceState.Revoking || this is PolymarketSessionKeyDeviceState.WaitingForPrevious

    private fun reportActivationFailed(userWalletId: UserWalletId) {
        messageSender.send(
            fastTradingActivationFailedMessage(
                onActivateClick = {
                    router.push(
                        PolymarketRoute.FastTradingActivation(
                            userWalletId = userWalletId,
                            action = PolymarketFastTradingActivationComponent.Action.Activate,
                        ),
                    )
                },
            ),
        )
    }

    private companion object {
        val FAST_TRADING_STATE_TIMEOUT = 3.seconds
    }
}