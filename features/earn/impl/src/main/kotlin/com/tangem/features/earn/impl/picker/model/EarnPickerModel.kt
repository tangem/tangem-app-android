package com.tangem.features.earn.impl.picker.model

import androidx.compose.ui.graphics.ImageBitmap
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.api.overview.EarnOverviewFetcher
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.ui.EarnRowInfoUM
import com.tangem.features.earn.flow.api.EarnDepositCapacity
import com.tangem.features.earn.impl.InnerEarnNavigator
import com.tangem.features.earn.impl.analytics.EarnAddFundsSource
import com.tangem.features.earn.impl.analytics.EarnNoFundsNoticeAnalytics
import com.tangem.features.earn.impl.analytics.EarnPickerAnalyticsEvent
import com.tangem.features.earn.impl.getfunds.EarnGetTokenSheetRequest
import com.tangem.features.earn.impl.guardedBy
import com.tangem.features.earn.impl.incentive.EarnIncentiveSheetRequest
import com.tangem.features.earn.impl.overview.EarnHeadlineSelector
import com.tangem.features.earn.impl.overview.EarnProductSummaries
import com.tangem.features.earn.impl.overview.EarnProductSummarySupplier
import com.tangem.features.earn.impl.overview.EarnProductsRegistry
import com.tangem.features.earn.impl.picker.EarnHeroClips
import com.tangem.features.earn.impl.picker.EarnHeroPosters
import com.tangem.features.earn.impl.picker.EarnPickerHeroClip
import com.tangem.features.earn.impl.picker.EarnPickerHeroVideo
import com.tangem.features.earn.impl.picker.EarnYieldPickerComponent
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerTab
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerUM
import com.tangem.features.earn.impl.redirect
import com.tangem.features.earn.impl.showReason
import com.tangem.features.earn.impl.widgets.calculator.EarnCalculatorComponent
import com.tangem.features.earn.product.api.analytics.withOfferParams
import com.tangem.features.earn.product.api.analytics.toAnalyticsApy
import com.tangem.features.earn.product.api.navigation.EarnFlowOpener
import com.tangem.features.earn.product.api.navigation.EarnInfoRoute
import com.tangem.features.earn.product.api.navigation.EarnPickerRoute
import com.tangem.features.earn.product.api.product.EarnActionHandler
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnHorizon
import com.tangem.features.earn.product.api.product.EarnPositionState
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProductSummary
import com.tangem.features.earn.product.api.product.EarnProjection
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnRowKind
import com.tangem.features.earn.product.api.product.toUM
import com.tangem.features.earn.product.api.session.EarnAction
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@Suppress("LongParameterList", "LargeClass")
@OptIn(ExperimentalCoroutinesApi::class)
@ModelScoped
internal class EarnPickerModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val registry: EarnProductsRegistry,
    summarySupplier: EarnProductSummarySupplier,
    private val headlineSelector: EarnHeadlineSelector,
    private val converter: EarnPickerConverter,
    singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val overviewFetcher: EarnOverviewFetcher,
    private val appScope: AppCoroutineScope,
    private val router: Router,
    private val uiMessageSender: UiMessageSender,
    private val urlOpener: UrlOpener,
    videoFactory: LoopingVideoController.Factory,
    private val heroClips: EarnHeroClips,
    private val heroPosters: EarnHeroPosters,
    private val cta: EarnPickerCta,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val depositCapacity: EarnDepositCapacity,
    private val toggles: EarnFeatureToggles,
) : Model(), EarnPickerClickIntents, EarnCalculatorComponent.ModelCallback {

    private val params: EarnYieldPickerComponent.Params = paramsContainer.require()

    private val navigator = InnerEarnNavigator(router, EarnFlowOpener.YieldPicker)

    /** One handler per offer for the lifetime of the screen: a handler may keep state between clicks. */
    private val handlers = mutableMapOf<EarnProductId, EarnActionHandler>()

    private val isRedirected = AtomicBoolean(false)

    private val hasSettled = AtomicBoolean(false)

    private val selectedId = MutableStateFlow(params.preselected)

    private val noFundsNotice = EarnNoFundsNoticeAnalytics(analyticsEventHandler)

    private var isScreenOpenedSent = false

    private var lastShown: Shown? = null

    private val summaries: Flow<EarnProductSummaries> = summarySupplier(params.userWalletId)

    /** One subscription per offer for the lifetime of the screen, so switching cards shows the known state at once. */
    private val offerStates = ConcurrentHashMap<EarnProductId, OfferState>()

    /** The selected id and its state change together: a frame with the new id and the old state would show Loading. */
    private val pick: StateFlow<Pick> = selectedId
        .flatMapLatest { id ->
            val product = id?.let(registry::find)
            if (id == null || product == null) {
                flowOf(Pick(offerId = id, selection = null))
            } else {
                offerStateOf(id, product).state.map { Pick(offerId = id, selection = Selection(id, product, it)) }
            }
        }
        .stateIn(modelScope, SharingStarted.Eagerly, Pick(offerId = params.preselected, selection = null))

    private val selection: StateFlow<Selection?> = pick
        .map { it.selection }
        .stateIn(modelScope, SharingStarted.Eagerly, null)

    /** `null` until the balance is known, and when the wallet has no status for the currency. */
    private val ethBalance: StateFlow<BigDecimal?> = singleAccountStatusListSupplier(params.userWalletId)
        .map { it.getCryptoCurrencyStatus(params.cryptoCurrency).getOrNull()?.value?.amount }
        .stateIn(modelScope, SharingStarted.Eagerly, null)

    private val capacity: Flow<CapacityFrame> = combine(selection, ethBalance, ::capacityRequest)
        .distinctUntilChanged()
        .flatMapLatest(::estimateCapacity)

    val projection: Flow<EarnProjection?> = selection
        .map { (it?.state as? EarnProductState.Ready)?.projection }
        .distinctUntilChanged()

    val incentiveRate: Flow<EarnProductRate?> = selection
        .map { (it?.state as? EarnProductState.Ready)?.incentiveRate }
        .distinctUntilChanged()

    val incentiveSheetRequests: SharedFlow<EarnIncentiveSheetRequest>
        field = MutableSharedFlow<EarnIncentiveSheetRequest>(extraBufferCapacity = 1)

    val getTokenSheetRequests: SharedFlow<EarnGetTokenSheetRequest>
        field = MutableSharedFlow<EarnGetTokenSheetRequest>(extraBufferCapacity = 1)

    val uiState: StateFlow<EarnPickerUM>
        field = MutableStateFlow(converter.initial(intents = this))

    private val heroPlayer = EarnPickerHeroPlayer(scope = modelScope, videoFactory = videoFactory, clips = heroClips)

    private val isDarkTheme = MutableStateFlow<Boolean?>(null)

    private val offeredIds = MutableStateFlow<List<EarnProductId>>(emptyList())

    private val heroClip = MutableStateFlow<EarnPickerHeroClip?>(null)

    val heroVideoState: StateFlow<LoopingVideoState?>
        get() = heroPlayer.state

    /** The first frame of the clip asked for, `null` until it is known. */
    val heroPoster: StateFlow<ImageBitmap?> = heroClip
        .flatMapLatest { clip -> clip?.let { posterOf(it.url) } ?: flowOf(null) }
        .stateIn(modelScope, SharingStarted.Eagerly, null)

    val rowInfo: StateFlow<EarnRowInfoUM?>
        field = MutableStateFlow(null)

    private var isScreenResumed = false
    private var isHeroVisible = true

    init {
        summaries
            .onEach(::onSummariesFrame)
            .launchIn(modelScope)

        if (toggles.isGauntletVaultEnabled) {
            combine(selectedId, isDarkTheme, ::heroClipOf)
                .onEach(::showHero)
                .launchIn(modelScope)
            combine(offeredIds, isDarkTheme.filterNotNull(), heroClips::urlsOf)
                .distinctUntilChanged()
                .onEach(heroPlayer::prefetch)
                .launchIn(modelScope)
        } else {
            showHero(EarnPickerHeroVideo.COMMON)
        }

        combine(
            flow = summaries,
            flow2 = pick,
            flow3 = ethBalance,
            flow4 = capacity,
            transform = ::createUiState,
        )
            .flowOn(dispatchers.default)
            .onEach { frame ->
                uiState.value = frame.um
                onShown(frame.shown)
            }
            .launchIn(modelScope)
    }

    fun setScreenResumed(isResumed: Boolean) {
        isScreenResumed = isResumed
        updateHeroVideoRunning()
    }

    fun setHeroVisible(isVisible: Boolean) {
        isHeroVisible = isVisible
        updateHeroVideoRunning()
    }

    fun onThemeChanged(isDarkTheme: Boolean) {
        this.isDarkTheme.value = isDarkTheme
    }

    override fun onDestroy() {
        heroPlayer.release()
        super.onDestroy()
    }

    private fun updateHeroVideoRunning() {
        heroPlayer.setRunning(isRunning = isScreenResumed && isHeroVisible)
    }

    private fun showHero(clip: EarnPickerHeroClip?) {
        heroClip.value = clip
        heroPlayer.show(clip)
    }

    private fun posterOf(url: String): Flow<ImageBitmap?> = flow {
        val cached = heroPosters.cached(url)
        emit(cached)
        if (cached == null) emit(heroPosters.load(url))
    }

    private fun heroClipOf(offerId: EarnProductId?, isDarkTheme: Boolean?): EarnPickerHeroClip? {
        if (offerId == null || isDarkTheme == null) return null
        return heroClips.clipOf(offerId, isDarkTheme)
    }

    private fun onSummariesFrame(frame: EarnProductSummaries) {
        val currencySummaries = frame[params.cryptoCurrency.id]
        val isPending = frame.isPending(params.cryptoCurrency.id)
        if (!isPending) hasSettled.set(true)
        resolveSelection(currencySummaries, isPending)
        redirectToActive(currencySummaries)
        if (!isPending) {
            prefetchStates(currencySummaries)
            offeredIds.value = currencySummaries.map { it.productId }
        }
    }

    private fun prefetchStates(currencySummaries: List<EarnProductSummary>) {
        currencySummaries.forEach { summary ->
            registry.find(summary.productId)?.let { product -> offerStateOf(summary.productId, product) }
        }
    }

    private fun offerStateOf(id: EarnProductId, product: EarnProduct): OfferState =
        offerStates.computeIfAbsent(id) { OfferState(id, product) }

    /**
     * A frame is usually partial at first (pending: the fastest product only), so nothing is chosen from it. A selection
     * that is still on a card stays; a plain product id picks the first offer of that product; otherwise the first
     * settled frame decides.
     */
    private fun resolveSelection(currencySummaries: List<EarnProductSummary>, isPending: Boolean) {
        if (currencySummaries.isEmpty() || isPending) return

        val chosen = selectedId.value
        if (currencySummaries.any { it.productId == chosen }) return

        selectedId.value = currencySummaries.firstOrNull { it.productId.productKey == chosen?.productKey }?.productId
            ?: currencySummaries.first().productId
    }

    private fun redirectToActive(currencySummaries: List<EarnProductSummary>) {
        if (!params.shouldRedirectToActive) return

        val best = activeTarget(currencySummaries) ?: return
        if (isRedirected.compareAndSet(false, true)) {
            router.redirect(
                current = EarnPickerRoute(preselected = params.preselected, shouldRedirectToActive = true),
                replacement = EarnInfoRoute(best.productId),
            )
        }
    }

    /** Cards and content both come from `selectedId`; until its `state()` answers, the content is `Loading`. */
    private fun createUiState(
        frame: EarnProductSummaries,
        pick: Pick,
        ethBalance: BigDecimal?,
        capacityFrame: CapacityFrame,
    ): Frame {
        val selectedId = pick.offerId
        val currencySummaries = frame[params.cryptoCurrency.id]
        val isPending = frame.isPending(params.cryptoCurrency.id)
        val chosen = selectedId?.let(registry::find)

        return when {
            isRedirecting(currencySummaries, isPending) -> Frame(converter.initial(intents = this))
            currencySummaries.isEmpty() && !isPending -> Frame(converter.unavailable(intents = this))
            selectedId == null || chosen == null || isAwaitingSelection(selectedId, currencySummaries) ->
                Frame(converter.initial(intents = this))
            else -> {
                val state = pick.selection?.state ?: EarnProductState.Loading
                val capacity = capacityOf(
                    selection = pick.selection,
                    balance = ethBalance,
                    frame = capacityFrame,
                )
                val um = converter.convert(
                    product = chosen,
                    state = state,
                    summaries = currencySummaries,
                    selectedId = selectedId,
                    ethBalance = ethBalance,
                    capacity = capacity,
                    intents = this,
                )
                Frame(
                    um = um,
                    shown = Shown(
                        offerId = selectedId,
                        product = chosen,
                        state = state,
                        summaries = currencySummaries,
                        ethBalance = ethBalance,
                        capacity = capacity,
                    ),
                )
            }
        }
    }

    /**
     * `Auto` never shows the picker: it waits while it is not known whether the currency has an active product, and
     * once there is one the redirect is on its way (or done), whichever thread gets here first. A refresh after the
     * first settled frame does not take the shown picker back.
     */
    private fun isRedirecting(currencySummaries: List<EarnProductSummary>, isPending: Boolean): Boolean =
        isRedirected.get() ||
            params.shouldRedirectToActive &&
            (isPending && !hasSettled.get() || activeTarget(currencySummaries) != null)

    /** A product the user picked elsewhere is the only target: another active product must not take its place */
    private fun activeTarget(currencySummaries: List<EarnProductSummary>): EarnProductSummary? {
        val preselected = params.preselected ?: return headlineSelector.bestActive(currencySummaries)
        return currencySummaries.firstOrNull { it.productId == preselected && it.position != null }
    }

    private fun capacityRequest(selection: Selection?, balance: BigDecimal?): CapacityRequest? {
        val state = selection?.state as? EarnProductState.Ready ?: return null
        val action = state.primary.action as? EarnFlowAction ?: return null
        if (balance == null || balance.signum() <= 0 || balance < state.limits.minDeposit) return null
        if (state.position != EarnPositionState.None || state.primary.guardedBy(state).block != null) return null
        return CapacityRequest(productId = selection.offerId, action = action, balance = balance)
    }

    /** A failed or hung estimate leaves the button to the balance: a network error must not block deposits. */
    private fun estimateCapacity(request: CapacityRequest?): Flow<CapacityFrame> {
        if (request == null) return flowOf(CapacityFrame(request = null, value = EarnPickerDepositCapacity.Unknown))

        return flow {
            emit(CapacityFrame(request = request, value = EarnPickerDepositCapacity.Loading))
            val result = withTimeoutOrNull(ESTIMATE_TIMEOUT) {
                depositCapacity.availableMax(
                    productId = request.productId,
                    params = paramsOf(request.productId),
                    action = request.action,
                    balance = request.balance,
                )
            }
            if (result == null) TangemLogger.e("Earn picker: deposit capacity of ${request.productId.value} timed out")
            val value = result?.getOrNull()?.let(EarnPickerDepositCapacity::Known) ?: EarnPickerDepositCapacity.Unknown
            emit(CapacityFrame(request = request, value = value))
        }
    }

    /** The UI frame can run before [capacity] reacts to a new balance or state: an older estimate must not decide. */
    private fun capacityOf(
        selection: Selection?,
        balance: BigDecimal?,
        frame: CapacityFrame,
    ): EarnPickerDepositCapacity {
        val request = capacityRequest(selection, balance) ?: return EarnPickerDepositCapacity.Unknown
        return if (frame.request == request) frame.value else EarnPickerDepositCapacity.Loading
    }

    private fun isAwaitingSelection(offerId: EarnProductId, currencySummaries: List<EarnProductSummary>): Boolean =
        currencySummaries.none { it.productId == offerId }

    private fun onShown(shown: Shown?) {
        if (shown == null) {
            noFundsNotice.onCta(null)
            return
        }

        lastShown = shown
        if (!isScreenOpenedSent) {
            isScreenOpenedSent = true
            val analytics = shown.product.analytics(paramsOf(shown.offerId))
            analyticsEventHandler.send(
                EarnPickerAnalyticsEvent.ScreenOpened(
                    source = params.source,
                    token = params.cryptoCurrency.symbol,
                    product = analytics.product,
                    currentApy = shown.summaries.apyOf(shown.offerId),
                    products = shown.summaries.size,
                ).withOfferParams(analytics),
            )
        }

        when (cta.kind(shown.state, shown.ethBalance, shown.capacity)) {
            // A re-estimate does not end the no-funds state the notice already reported
            EarnPickerCta.Kind.Loading -> Unit
            EarnPickerCta.Kind.AddFunds -> noFundsNotice.onCta(
                EarnNoFundsNoticeAnalytics.Notice(
                    token = params.cryptoCurrency.symbol,
                    analytics = shown.product.analytics(paramsOf(shown.offerId)),
                ),
            )
            else -> noFundsNotice.onCta(null)
        }
    }

    private fun List<EarnProductSummary>.apyOf(id: EarnProductId): String? =
        firstOrNull { it.productId == id }?.rate?.toAnalyticsApy()

    private fun sendForSelectedProduct(event: (product: String) -> EarnPickerAnalyticsEvent) {
        val offerId = selectedId.value ?: return
        val analytics = registry.find(offerId)?.analytics(paramsOf(offerId)) ?: return
        analyticsEventHandler.send(event(analytics.product).withOfferParams(analytics))
    }

    private fun sendProductChip(id: EarnProductId) {
        val summaries = lastShown?.summaries ?: return
        val position = summaries.indexOfFirst { it.productId == id }
        val analytics = registry.find(id)?.analytics(paramsOf(id))
        if (position < 0 || analytics == null) return

        analyticsEventHandler.send(
            EarnPickerAnalyticsEvent.ProductChip(
                product = analytics.product,
                position = position + 1,
                currentApy = summaries.apyOf(id),
            ).withOfferParams(analytics),
        )
    }

    override fun onProductClick(id: EarnProductId) {
        if (id == selectedId.value) return

        sendProductChip(id)
        selectedId.value = id
    }

    override fun onActionClick(offerId: EarnProductId, action: EarnAction) {
        val product = registry.find(offerId)
        if (product == null) {
            TangemLogger.e("Earn picker: no product for ${offerId.value}, action ${action.id} dropped")
            return
        }
        val analytics = product.analytics(paramsOf(offerId))
        analyticsEventHandler.send(
            EarnPickerAnalyticsEvent.StartEarning(
                product = analytics.product,
                currentApy = lastShown?.summaries?.apyOf(offerId),
            ).withOfferParams(analytics),
        )
        handlers
            .getOrPut(offerId) { product.actionHandler(paramsOf(offerId), navigator) }
            .onActionClick(action)
    }

    override fun onBlockedClick(block: EarnBlock) {
        uiMessageSender.showReason(block)
    }

    override fun onRetryClick(offerId: EarnProductId) {
        val product = registry.find(offerId)
        if (product == null) {
            TangemLogger.e("Earn picker: no product for ${offerId.value}, retry dropped")
            return
        }
        modelScope.launch {
            appScope.async {
                product.refresh(paramsOf(offerId)).onLeft {
                    TangemLogger.e("Earn picker: refresh of ${offerId.value} failed", it)
                }
            }.await()
            offerStateOf(offerId, product).restart()
        }
    }

    override fun onOverviewRetryClick() {
        appScope.launch {
            overviewFetcher(EarnOverviewFetcher.Params(params.userWalletId, params.cryptoCurrency)).onLeft {
                TangemLogger.e("Earn picker: overview fetch failed", it)
            }
        }
    }

    override fun onIncentiveClick() {
        val current = selection.value ?: return
        val ready = current.state as? EarnProductState.Ready ?: return
        val product = current.product

        if (ready.apyPeriods.isEmpty()) {
            TangemLogger.e("Earn picker: ${current.offerId.value} has an incentive but no APY periods")
        } else {
            incentiveSheetRequests.tryEmit(
                EarnIncentiveSheetRequest(
                    rate = ready.rate,
                    rateType = product.rateType,
                    periods = ready.apyPeriods,
                    history = { period -> product.apyHistory(paramsOf(current.offerId), period) },
                ),
            )
        }
    }

    override fun onTabClick(tab: EarnPickerTab) {
        sendForSelectedProduct { EarnPickerAnalyticsEvent.Tab(product = it, tab = tab) }
    }

    override fun onHorizonChange(horizon: EarnHorizon) {
        sendForSelectedProduct { EarnPickerAnalyticsEvent.CalculatorHorizon(product = it, horizon = horizon) }
    }

    override fun onInputChange(input: EarnCalculatorComponent.Input) {
        sendForSelectedProduct { EarnPickerAnalyticsEvent.CalculatorInput(product = it, input = input) }
    }

    override fun onInfoClick(info: EarnRowInfo, row: EarnRowKind?) {
        sendForSelectedProduct { EarnPickerAnalyticsEvent.DetailRow(product = it, row = row) }
        rowInfo.value = info.toUM()
    }

    fun onRowInfoDismiss() {
        rowInfo.value = null
    }

    override fun onLinkClick(url: String, row: EarnRowKind?) {
        sendForSelectedProduct { EarnPickerAnalyticsEvent.DetailRow(product = it, row = row) }
        urlOpener.openUrl(url)
    }

    override fun onAddFundsClick() {
        val source = EarnAddFundsSource.YieldPicker
        analyticsEventHandler.send(EarnPickerAnalyticsEvent.AddFunds(params.cryptoCurrency.symbol, source))
        getTokenSheetRequests.tryEmit(EarnGetTokenSheetRequest(params.userWalletId, params.cryptoCurrency, source))
    }

    override fun onCloseClick() {
        router.pop()
    }

    private fun paramsOf(offerId: EarnProductId) =
        EarnProduct.Params(userWalletId = params.userWalletId, currency = params.cryptoCurrency, productId = offerId)

    private inner class OfferState(id: EarnProductId, product: EarnProduct) {

        /** Bumped by Retry: a `state()` that failed has completed, so only a new collection can see the refreshed data. */
        private val restarts = MutableStateFlow(0)

        val state: StateFlow<EarnProductState> = restarts
            .flatMapLatest {
                product.state(paramsOf(id)).catch { error ->
                    TangemLogger.e("Earn picker: state of ${id.value} failed", error)
                    emit(EarnProductState.Unavailable)
                }
            }
            .stateIn(modelScope, SharingStarted.Eagerly, EarnProductState.Loading)

        fun restart() {
            restarts.update { it + 1 }
        }
    }

    private data class Selection(val offerId: EarnProductId, val product: EarnProduct, val state: EarnProductState)

    private data class Pick(val offerId: EarnProductId?, val selection: Selection?)

    private data class Shown(
        val offerId: EarnProductId,
        val product: EarnProduct,
        val state: EarnProductState,
        val summaries: List<EarnProductSummary>,
        val ethBalance: BigDecimal?,
        val capacity: EarnPickerDepositCapacity,
    )

    private data class Frame(val um: EarnPickerUM, val shown: Shown? = null)

    private data class CapacityRequest(
        val productId: EarnProductId,
        val action: EarnFlowAction,
        val balance: BigDecimal,
    )

    private data class CapacityFrame(val request: CapacityRequest?, val value: EarnPickerDepositCapacity)

    private companion object {
        val ESTIMATE_TIMEOUT = 10.seconds
    }
}