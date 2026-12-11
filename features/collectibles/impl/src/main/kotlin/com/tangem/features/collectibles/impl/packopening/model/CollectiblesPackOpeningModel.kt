package com.tangem.features.collectibles.impl.packopening.model

import coil.request.Disposable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.media.VideoLoadState
import com.tangem.core.res.R
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.domain.collectibles.account.covers
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusFetcher
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.models.BuybackError
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.domain.collectibles.models.OpenPackRequest
import com.tangem.domain.collectibles.models.OpenPackStep
import com.tangem.domain.collectibles.models.OpenedCollectiblePack
import com.tangem.domain.collectibles.usecase.BuybackCollectibleUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleBuybackOfferUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachineUseCase
import com.tangem.domain.collectibles.usecase.OpenCollectiblePackUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.account.CollectiblesVaultBalance
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesCardAnalyticsParams
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.CardSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ErrorSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.PackUnopenedSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.features.collectibles.impl.common.ui.handleRegionStatus
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.buyback.BuybackBlockaidDelegate
import com.tangem.features.collectibles.impl.common.buyback.BuybackBlockaidHost
import com.tangem.features.collectibles.impl.common.buyback.BuybackState
import com.tangem.features.collectibles.impl.common.buyback.PendingBuyback
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.packopening.CollectiblesConfirmOrderBottomSheetConfig
import com.tangem.features.collectibles.impl.packopening.CollectiblesPackOpeningComponent
import com.tangem.features.collectibles.impl.packopening.PackOpeningConst
import com.tangem.features.collectibles.impl.packopening.model.converter.CollectiblesAutoBuybackConverter
import com.tangem.features.collectibles.impl.packopening.model.converter.CollectiblesPackOpeningConverter
import com.tangem.features.collectibles.impl.packopening.model.converter.CollectiblesRewardCardConverter
import com.tangem.features.collectibles.impl.packopening.model.converter.CollectiblesSellBackButtonConverter
import com.tangem.features.collectibles.impl.packopening.ui.state.CollectiblesPackOpeningUM
import com.tangem.features.collectibles.impl.packopening.ui.state.CollectiblesPackOpeningUM.Stage
import com.tangem.features.collectibles.impl.packopening.video.PackRevealVideoPlayer
import com.tangem.features.collectibles.impl.packopening.video.source.PackRevealAsset
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.PeriodicTask
import com.tangem.utils.coroutines.SingleTaskScheduler
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import com.tangem.features.collectibles.impl.packopening.ui.state.RewardCardUM

@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class CollectiblesPackOpeningModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val getMachineUseCase: GetCollectibleGachaMachineUseCase,
    private val accountStatusSupplier: CollectiblesAccountStatusSupplier,
    private val accountStatusFetcher: CollectiblesAccountStatusFetcher,
    private val openCollectiblePackUseCase: OpenCollectiblePackUseCase,
    private val getBuybackOfferUseCase: GetCollectibleBuybackOfferUseCase,
    private val buybackCollectibleUseCase: BuybackCollectibleUseCase,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val messageSender: UiMessageSender,
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase,
    private val router: Router,
    private val imagePreloader: ImagePreloader,
    playerFactory: PackRevealVideoPlayer.Factory,
    paramsContainer: ParamsContainer,
    private val blockaid: BuybackBlockaidDelegate,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model(), BuybackBlockaidHost by blockaid {

    private val params = paramsContainer.require<CollectiblesPackOpeningComponent.Params>()

    val uiState: StateFlow<CollectiblesPackOpeningUM>
        field = MutableStateFlow<CollectiblesPackOpeningUM>(
            CollectiblesPackOpeningUM.Loading(onBackClick = ::onBackClick, onCloseClick = ::onCloseClick),
        )

    val bottomSheetNavigation = SlotNavigation<CollectiblesConfirmOrderBottomSheetConfig>()
    private val openPackStep = MutableStateFlow<OpenPackStep>(OpenPackStep.NotStarted)
    private val reveal = MutableStateFlow(RevealState())

    private var machine: CollectibleGachaMachine? = null
    private var vaultBalance: CollectiblesVaultBalance? = null

    private val buyback = MutableStateFlow<BuybackState>(BuybackState.Unavailable)
    private val buybackOfferPolling = SingleTaskScheduler<CollectibleBuybackOffer?>()
    private val isBuybackOfferPollingAllowed = MutableStateFlow(true)

    private val isComponentResumed = MutableStateFlow(false)
    private val isDarkTheme = MutableStateFlow<Boolean?>(null)

    private val player = playerFactory.create(
        scope = modelScope,
        listener = object : PackRevealVideoPlayer.Listener {
            override fun onCardRevealReached() = onCardReveal()
        },
    )

    private val sellBackButtonConverter = CollectiblesSellBackButtonConverter(
        isHotWallet = userWalletsListRepository.getSyncOrNull(params.userWalletId)?.isHotWallet == true,
    )

    private val orderConverter = CollectiblesPackOpeningConverter(
        onBackClick = ::onBackClick,
        onCloseClick = ::onCloseClick,
        onApproveClick = ::onApproveClick,
        reveal = CollectiblesPackOpeningUM.RevealUM(
            card = null,
            onKeepCardClick = ::onKeepCardClick,
            onSellBackClick = ::onSellBackClick,
            sellBack = sellBackButtonConverter.convert(BuybackState.Unavailable),
            onPackAnimationFinished = ::onPackAnimationFinished,
            onRevealTap = ::onRevealTap,
            onCardTap = ::onCardTap,
            onSurfaceAttached = player::attachSurface,
            onSurfaceDetached = player::detachSurface,
        ),
    )

    init {
        blockaid.bind(onCancel = ::onBuybackBlockaidCancel, onContinue = ::onBuybackBlockaidContinue)
        loadMachine()
        recheckLinkage()
        params.reopenTxId?.let { txId -> runOpenPack(OpenPackRequest.Reopen(txId)) }
    }

    private fun recheckLinkage() {
        modelScope.launch {
            accountStatusFetcher(CollectiblesAccountStatusFetcher.Params(params.userWalletId))
                .onLeft { TangemLogger.e("Unable to refresh the collectibles account", it) }
        }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }

    fun onResume() {
        isComponentResumed.value = true
        player.setRunning(isRunning = true)
    }

    fun onPause() {
        isComponentResumed.value = false
        player.setRunning(isRunning = false)
    }

    fun onThemeChanged(isDarkTheme: Boolean) {
        this.isDarkTheme.value = isDarkTheme
    }

    private fun loadMachine(skipCache: Boolean = false) {
        modelScope.launch {
            getMachineUseCase(externalId = params.externalId, skipCache = skipCache)
                .fold(
                    ifLeft = {
                        uiState.value = CollectiblesPackOpeningUM.Error(
                            onBackClick = ::onBackClick,
                            onCloseClick = ::onCloseClick,
                            message = resourceReference(R.string.collectibles_machine_load_error),
                            onReloadClick = ::reloadMachine,
                        )
                    },
                    ifRight = { machine ->
                        preloadReveal(machine.revealAssets)
                        observeBalance(machine)
                    },
                )
        }
    }

    private fun reloadMachine() {
        val error = uiState.value as? CollectiblesPackOpeningUM.Error ?: return
        if (error.isReloading) return

        uiState.value = error.copy(isReloading = true)
        loadMachine(skipCache = true)
    }

    // The catalogue below in the stack keeps this flow subscribed, so the balance is replayed without a request
    private suspend fun observeBalance(machine: CollectibleGachaMachine) {
        this.machine = machine

        val statusFlow = accountStatusSupplier(params.userWalletId)
        val vaultBalanceFlow = statusFlow
            .mapNotNull { status -> status.balance }
            .distinctUntilChanged()
            .onEach { balance -> vaultBalance = balance }
        val isRelinkRequiredFlow = statusFlow
            .map { status -> status is CollectiblesAccountStatusValue.UpdateRequired }
            .distinctUntilChanged()

        combine(
            flow = vaultBalanceFlow,
            flow2 = isRelinkRequiredFlow,
            flow3 = openPackStep,
            flow4 = reveal,
            flow5 = buyback,
        ) { vaultBalance, isRelinkRequired, step, reveal, buyback ->
            val content = orderConverter.convert(
                CollectiblesPackOpeningConverter.Input(
                    machine = machine,
                    vaultBalance = vaultBalance,
                    step = step,
                    isRelinkRequired = isRelinkRequired,
                ),
            )
            content.copy(
                reveal = content.reveal.copy(
                    card = reveal.card,
                    stage = reveal.stage,
                    isFullReveal = reveal.isFullReveal,
                    isSkipped = reveal.isSkipped,
                    sellBack = sellBackButtonConverter.convert(buyback),
                    isKeepCardEnabled = buyback !is BuybackState.InProgress,
                ),
            )
        }.collect { content -> uiState.value = content }
    }

    private fun preloadReveal(assets: CollectibleGachaMachine.RevealAssets?) {
        modelScope.launch { player.preloadSkipSound(assets?.skipAudioUrl) }
        modelScope.launch {
            combine(isDarkTheme.filterNotNull(), reveal.map { it.stage == Stage.Order }, ::Pair)
                .distinctUntilChanged()
                .collectLatest { (isDark, isOrder) ->
                    if (!isOrder) return@collectLatest

                    val videoUrl = if (isDark) assets?.darkVideoUrl else assets?.lightVideoUrl
                    player.preloadVideo(videoUrl?.let { PackRevealAsset(videoUrl = it) })
                }
        }
    }

    private fun onApproveClick() {
        machine?.let { machine ->
            analyticsEventHandler.send(CollectiblesAnalyticsEvent.ApproveClicked(machine, params.isTurboEnabled))
        }

        // Re-checked on tap, the same rule the button is drawn by
        if (!hasEnoughFunds()) {
            showErrorToast(resourceReference(R.string.collectibles_confirm_order_not_enough_funds_button))
            return
        }

        runOpenPack(OpenPackRequest.Buy(machineId = params.externalId))
    }

    private fun runOpenPack(request: OpenPackRequest) {
        val step = openPackStep.value
        if (step !is OpenPackStep.NotStarted && step !is OpenPackStep.Failed) return

        val userWallet = userWalletsListRepository.getSyncOrNull(params.userWalletId) ?: run {
            showOpenPackError(OpenPackStep.Failed.PurchaseFailed)
            openPackStep.value = OpenPackStep.Failed.PurchaseFailed
            return
        }

        openPackStep.value = when (request) {
            is OpenPackRequest.Buy -> OpenPackStep.Generating
            is OpenPackRequest.Reopen -> OpenPackStep.Confirming
        }

        modelScope.launch {
            openCollectiblePackUseCase(userWallet, request, params.isTurboEnabled).collect { step ->
                openPackStep.value = step

                when (step) {
                    is OpenPackStep.Failed -> showOpenPackError(step)
                    is OpenPackStep.AutoBuybacked -> showAutoBuyback(step)
                    is OpenPackStep.Opened -> {
                        observeBuybackOfferPolling(step.pack)
                        launchPack(step.pack)
                    }
                    OpenPackStep.NotStarted,
                    OpenPackStep.Generating,
                    OpenPackStep.Confirming,
                    OpenPackStep.Opening,
                    -> Unit
                }
            }
        }
    }

    private suspend fun launchPack(pack: OpenedCollectiblePack) {
        val cardImages = preloadCardImages(pack)
        val isFull = awaitVideo() == VideoLoadState.Ready

        cardImages.await()

        if (isFull) player.start()

        reveal.update { state ->
            state.copy(
                stage = Stage.Launching,
                isFullReveal = isFull,
                card = CollectiblesRewardCardConverter.convert(pack),
            )
        }
    }

    private fun hasEnoughFunds(): Boolean {
        val machine = machine ?: return false
        val balance = vaultBalance ?: return false

        return balance.covers(machine)
    }

    private fun showOpenPackError(failure: OpenPackStep.Failed) {
        when (failure) {
            is OpenPackStep.Failed.PackUnopened -> {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.PackUnopenedShown(PackUnopenedSource.Spin))
                bottomSheetNavigation.activate(CollectiblesConfirmOrderBottomSheetConfig.PackUnopened(failure.txId))
            }
            OpenPackStep.Failed.LowInventory -> {
                machine?.let { machine ->
                    analyticsEventHandler.send(CollectiblesAnalyticsEvent.LowInventory(machine, params.isTurboEnabled))
                }
                bottomSheetNavigation.activate(
                    CollectiblesConfirmOrderBottomSheetConfig.LowInventory(params.isTurboEnabled),
                )
            }
            is OpenPackStep.Failed.OpenFailed -> {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.FailedToOpenPack())
                router.replaceCurrent(CollectiblesRoute.PackOpenFailed(failure.txId))
            }
            OpenPackStep.Failed.Refunded,
            OpenPackStep.Failed.Refunding,
            -> {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.RefundOnTheWayShown())
                bottomSheetNavigation.activate(CollectiblesConfirmOrderBottomSheetConfig.RefundOnTheWay)
            }
            OpenPackStep.Failed.PurchaseFailed -> {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.PurchasePack))
                showErrorToast(resourceReference(R.string.common_something_went_wrong))
            }
            OpenPackStep.Failed.Unexpected -> {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.OpenPack))
                showErrorToast(resourceReference(R.string.common_something_went_wrong))
            }
        }
    }

    private suspend fun showAutoBuyback(step: OpenPackStep.AutoBuybacked) {
        step.pack?.images?.thumbnail?.let { url ->
            withTimeoutOrNull(PackOpeningConst.CARD_IMAGES_TIMEOUT_MS.milliseconds) {
                imagePreloader.preload(url).job.await()
            }
        }

        bottomSheetNavigation.activate(
            CollectiblesAutoBuybackConverter.convert(
                CollectiblesAutoBuybackConverter.Input(amount = step.amount, price = machine?.price, pack = step.pack),
            ),
        )
    }

    private fun showErrorToast(label: TextReference) {
        messageSender.send(
            TangemToastMessage(label = label, appearance = TangemToast.Appearance.Error, isClosable = false),
        )
    }

    fun onReopenPack(txId: String) {
        bottomSheetNavigation.dismiss()
        runOpenPack(OpenPackRequest.Reopen(txId))
    }

    fun onEnableTurboMode() {
        bottomSheetNavigation.dismiss()
        router.pop()
    }

    fun onOpenAgain() {
        bottomSheetNavigation.dismiss()

        if (params.reopenTxId == null) {
            router.pop()
        } else {
            router.replaceCurrent(CollectiblesRoute.MachineDetails(externalId = params.externalId))
        }
    }

    fun onExplorePacks() {
        bottomSheetNavigation.dismiss()
        router.popTo(CollectiblesRoute.Main(params.userWalletId))
    }

    fun onDismissBottomSheet() {
        bottomSheetNavigation.dismiss()
    }

    /** Completes once both faces are in the image cache, or at the timeout; failed loads count as done. */
    private fun preloadCardImages(pack: OpenedCollectiblePack): Deferred<Unit> {
        val loads: List<Disposable> = listOf(pack.images.front, pack.images.back).map(imagePreloader::preload)

        return modelScope.async {
            withTimeoutOrNull(PackOpeningConst.CARD_IMAGES_TIMEOUT_MS.milliseconds) {
                loads.forEach { load -> load.job.await() }
            }
        }
    }

    private suspend fun awaitVideo(): VideoLoadState? =
        withTimeoutOrNull(PackOpeningConst.VIDEO_READY_TIMEOUT_MS.milliseconds) {
            player.videoLoadState.firstOrNull { it != VideoLoadState.Loading }
        }

    private fun onPackAnimationFinished() {
        val state = reveal.updateAndGet {
            it.copy(stage = if (it.isFullReveal && !it.isCardRevealReached) Stage.Reveal else Stage.Reward)
        }
        if (!state.isFullReveal) player.playSkipSound()
    }

    private fun onCardReveal() = reveal.update { state ->
        if (state.stage == Stage.Reveal) state.copy(stage = Stage.Reward) else state.copy(isCardRevealReached = true)
    }

    private fun onRevealTap() {
        if (reveal.value.stage != Stage.Reveal) return
        if (player.skipToReveal()) reveal.update { it.copy(isSkipped = true) }
    }

    private fun onKeepCardClick() {
        if (isBuybackRunning()) return

        val card = openedCard()
        val machine = machine
        if (card != null && machine != null) {
            analyticsEventHandler.send(CollectiblesAnalyticsEvent.KeepCardClicked(card, machine.categoryId))
        }

        messageSender.send(
            TangemToastMessage(
                label = resourceReference(R.string.collectibles_open_pack_keep_card_success),
                appearance = TangemToast.Appearance.Success,
                isClosable = false,
            ),
        )
        router.pop()
    }

    // TODO waiting for Collector Crypt: whether "not available" can turn into "available", or one check is enough
    // Driven by state: polls only while there is no offer and the screen is in front
    private fun observeBuybackOfferPolling(pack: OpenedCollectiblePack) {
        combine(
            flow = buyback.map { it is BuybackState.Unavailable },
            flow2 = isComponentResumed,
            flow3 = isBuybackOfferPollingAllowed,
        ) { isUnavailable, isResumed, isAllowed ->
            isUnavailable && isResumed && isAllowed
        }
            .distinctUntilChanged()
            .onEach { shouldPoll ->
                if (shouldPoll) startBuybackOfferPolling(pack) else buybackOfferPolling.cancelTask()
            }
            .launchIn(modelScope)
    }

    private fun startBuybackOfferPolling(pack: OpenedCollectiblePack) {
        buybackOfferPolling.scheduleTask(
            scope = modelScope,
            task = PeriodicTask(
                delay = BUYBACK_OFFER_POLLING_DELAY_MS,
                task = {
                    getBuybackOfferUseCase(userWalletId = params.userWalletId, nftAddress = pack.nftAddress)
                        .fold(ifLeft = { Result.failure(it.cause) }, ifRight = { Result.success(it) })
                },
                onSuccess = { offer ->
                    if (offer != null && buyback.value is BuybackState.Unavailable) {
                        isBuybackOfferPollingAllowed.value = false
                        buyback.value = BuybackState.Available(offer)
                    }
                },
                onError = { error -> TangemLogger.e("Unable to check the buyback offer", error) },
            ),
        )
    }

    private fun onSellBackClick() {
        val offer = (buyback.value as? BuybackState.Available)?.offer ?: return
        val pack = (openPackStep.value as? OpenPackStep.Opened)?.pack ?: return

        analyticsEventHandler.send(
            CollectiblesAnalyticsEvent.BuybackClicked(
                card = CollectiblesCardAnalyticsParams.from(pack),
                source = CardSource.AfterPurchase,
                categoryId = machine?.categoryId,
            ),
        )
        buyback.value = BuybackState.InProgress(offer)
        modelScope.launch {
            val status = getRegionStatusUseCase(params.userWalletId)
            val isAllowed = handleRegionStatus(status) { countryCode ->
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.RegionRestrictionsShown(countryCode, RegionRestrictionSource.Buyback),
                )
                bottomSheetNavigation.activate(CollectiblesConfirmOrderBottomSheetConfig.RegionRestricted(countryCode))
            }
            if (!isAllowed) {
                buyback.value = BuybackState.Available(offer)
                return@launch
            }

            val userWallet = userWalletsListRepository.getSyncOrNull(params.userWalletId)
                ?: return@launch onBuybackFailed(BuybackError.Unexpected, offer, pack.nftAddress)

            buybackCollectibleUseCase.prepare(userWallet, pack.nftAddress).fold(
                ifLeft = { error -> onBuybackFailed(error, offer, pack.nftAddress) },
                ifRight = { prepared ->
                    val pending = PendingBuyback(
                        userWallet = userWallet,
                        prepared = prepared,
                        offer = offer,
                        nftAddress = pack.nftAddress,
                    )
                    blockaid.handle(pending)
                },
            )
        }
    }

    private fun onBuybackBlockaidCancel(pending: PendingBuyback) {
        buyback.value = BuybackState.Available(pending.offer)
    }

    private fun onBuybackBlockaidContinue(pending: PendingBuyback) {
        modelScope.launch { confirmBuyback(pending) }
    }

    private suspend fun confirmBuyback(pending: PendingBuyback) {
        buybackCollectibleUseCase.confirm(pending.userWallet, pending.prepared).fold(
            ifLeft = { error -> onBuybackFailed(error, pending.offer, pending.nftAddress) },
            ifRight = {
                messageSender.send(
                    TangemToastMessage(
                        label = resourceReference(
                            id = R.string.collectibles_open_pack_sell_back_success,
                            formatArgs = wrappedList(pending.offer.amount.formatUsd()),
                        ),
                        appearance = TangemToast.Appearance.Success,
                        isClosable = false,
                    ),
                )
                router.pop()
            },
        )
    }

    private fun onBuybackFailed(error: BuybackError, offer: CollectibleBuybackOffer, nftAddress: String) {
        when (error) {
            BuybackError.Cancelled, BuybackError.CardRefused -> {
                buyback.value = BuybackState.Available(offer)
            }
            BuybackError.Unexpected -> {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Buyback))
                buyback.value = BuybackState.Available(offer)
                showErrorToast(resourceReference(R.string.unexpected_error_description))
            }
            // The sale may have landed, so the offer is asked for once more instead of being polled
            BuybackError.NotConfirmed -> {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Buyback))
                showErrorToast(resourceReference(R.string.common_something_went_wrong))
                recheckBuybackOffer(nftAddress)
            }
        }
    }

    private fun recheckBuybackOffer(nftAddress: String) = modelScope.launch {
        val offer = getBuybackOfferUseCase(userWalletId = params.userWalletId, nftAddress = nftAddress)
            .onLeft { error -> TangemLogger.e("Unable to recheck the buyback offer", error.cause) }
            .getOrNull()

        buyback.value = if (offer == null) BuybackState.Unavailable else BuybackState.Available(offer)
    }

    private fun onBackClick() {
        if (isOpeningRunning() || isBuybackRunning()) return

        router.pop()
    }

    private fun onCloseClick() {
        if (isOpeningRunning() || isBuybackRunning()) return

        router.popTo(CollectiblesRoute.Main(params.userWalletId))
    }

    private fun isOpeningRunning(): Boolean = when (openPackStep.value) {
        OpenPackStep.Generating, OpenPackStep.Confirming, OpenPackStep.Opening -> true
        is OpenPackStep.Opened -> reveal.value.stage != Stage.Reward
        else -> false
    }

    private fun isBuybackRunning(): Boolean = buyback.value is BuybackState.InProgress

    private fun onCardTap() {
        openedCard()?.let { card -> analyticsEventHandler.send(CollectiblesAnalyticsEvent.CardTapped(card)) }
    }

    private fun openedCard(): CollectiblesCardAnalyticsParams? {
        val pack = (openPackStep.value as? OpenPackStep.Opened)?.pack ?: return null
        return CollectiblesCardAnalyticsParams.from(pack)
    }

    private data class RevealState(
        val stage: Stage = Stage.Order,
        val isFullReveal: Boolean = true,
        val isCardRevealReached: Boolean = false,
        val isSkipped: Boolean = false,
        val card: RewardCardUM? = null,
    )

    private companion object {

        const val BUYBACK_OFFER_POLLING_DELAY_MS = 5_000L
    }
}