package com.tangem.features.collectibles.impl.nftdetails.model

import arrow.core.getOrElse
import coil.request.SuccessResult
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.collectibles.models.BuybackError
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.PreparedBuyback
import com.tangem.domain.collectibles.usecase.BuybackCollectibleUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleBuybackOfferUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleNftDetailsUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.domain.collectibles.usecase.RemoveCollectibleFromInventoryUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.buyback.BuybackState
import com.tangem.features.collectibles.impl.common.buyback.buybackBlockaidSheetUM
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.common.time.CollectiblesClock
import com.tangem.features.collectibles.impl.common.ui.handleRegionStatus
import com.tangem.features.collectibles.impl.common.ui.rewardcard.DEFAULT_CARD_ASPECT
import com.tangem.features.collectibles.impl.nftdetails.CollectiblesNftDetailsBottomSheetConfig
import com.tangem.features.collectibles.impl.nftdetails.CollectiblesNftDetailsComponent
import com.tangem.features.collectibles.impl.nftdetails.model.converter.CollectiblesNftDetailsConverter
import com.tangem.features.collectibles.impl.nftdetails.ui.state.CollectiblesNftDetailsUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@Suppress("LongParameterList")
@ModelScoped
internal class CollectiblesNftDetailsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val getNftDetailsUseCase: GetCollectibleNftDetailsUseCase,
    private val getBuybackOfferUseCase: GetCollectibleBuybackOfferUseCase,
    private val buybackCollectibleUseCase: BuybackCollectibleUseCase,
    private val removeFromInventoryUseCase: RemoveCollectibleFromInventoryUseCase,
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val imagePreloader: ImagePreloader,
    private val clock: CollectiblesClock,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesNftDetailsComponent.Params>()

    private val nft = MutableStateFlow<CollectibleNft?>(null)
    private val buyback = MutableStateFlow<BuybackState>(BuybackState.Unavailable)
    private val cardAspect = MutableStateFlow<Float?>(null)

    val uiState: StateFlow<CollectiblesNftDetailsUM> = combine(
        flow = nft,
        flow2 = buyback,
        flow3 = cardAspect,
        flow4 = clock.ticks(),
    ) { nft, buyback, cardAspect, now ->
        CollectiblesNftDetailsConverter.convert(nft = nft, buyback = buyback, cardAspect = cardAspect, now = now)
    }.stateIn(
        scope = modelScope,
        started = SharingStarted.WhileSubscribed(),
        initialValue = CollectiblesNftDetailsUM.Loading,
    )

    val bottomSheetNavigation = SlotNavigation<CollectiblesNftDetailsBottomSheetConfig>()
    val buybackBlockaidNavigation = SlotNavigation<Unit>()
    val buybackBlockaidSheetUM: BlockaidSheetUM = buybackBlockaidSheetUM(
        onCancel = ::onPendingBuybackCancel,
        onContinue = ::onPendingBuybackContinue,
    )

    private var flaggedBuyback: PendingBuyback? = null

    init {
        loadCard()
    }

    fun onBackClick() {
        if (isBuybackRunning()) return

        router.pop()
    }

    fun onCloseClick() {
        if (isBuybackRunning()) return

        router.popTo(CollectiblesRoute.Main(params.userWalletId))
    }

    fun onDismissBottomSheet() {
        bottomSheetNavigation.dismiss()
    }

    fun onBuybackClick() {
        val offer = (buyback.value as? BuybackState.Available)?.offer ?: return
        // The footer hides on the next clock tick only, so a tap may still land on an offer that just expired
        if (offer.expiresAt?.isAfter(clock.now()) == false) {
            buyback.value = BuybackState.Unavailable
            return
        }

        buyback.value = BuybackState.InProgress(offer)
        modelScope.launch {
            val status = getRegionStatusUseCase(params.userWalletId)
            val isAllowed = handleRegionStatus(status) { countryCode ->
                bottomSheetNavigation.activate(CollectiblesNftDetailsBottomSheetConfig.RegionRestricted(countryCode))
            }
            if (!isAllowed) {
                buyback.value = BuybackState.Available(offer)
                return@launch
            }

            val userWallet = userWalletsListRepository.getSyncOrNull(params.userWalletId)
                ?: return@launch onBuybackFailed(BuybackError.Unexpected, offer)

            buybackCollectibleUseCase.prepare(userWallet, params.nftAddress).fold(
                ifLeft = { error -> onBuybackFailed(error, offer) },
                ifRight = { prepared ->
                    if (prepared.isFlagged) {
                        showBuybackBlockaidSheet(
                            PendingBuyback(userWallet = userWallet, prepared = prepared, offer = offer),
                        )
                    } else {
                        confirmBuyback(userWallet = userWallet, prepared = prepared, offer = offer)
                    }
                },
            )
        }
    }

    /** The slot is not saved, so a recreated component asks for the sheet the user has not answered yet. */
    fun restoreBuybackBlockaidSheet() {
        if (flaggedBuyback != null) buybackBlockaidNavigation.activate(Unit)
    }

    private fun showBuybackBlockaidSheet(flagged: PendingBuyback) {
        // TODO [REDACTED_TASK_KEY]: send the Blockaid sheet shown event once its name is in Amplitude
        flaggedBuyback = flagged
        buybackBlockaidNavigation.activate(Unit)
    }

    private fun onPendingBuybackCancel() {
        val flagged = flaggedBuyback ?: return
        flaggedBuyback = null
        buybackBlockaidNavigation.dismiss()
        // TODO [REDACTED_TASK_KEY]: send the Blockaid sheet Cancel event once its name is in Amplitude
        buyback.value = BuybackState.Available(flagged.offer)
    }

    private fun onPendingBuybackContinue() {
        val flagged = flaggedBuyback ?: return
        flaggedBuyback = null
        buybackBlockaidNavigation.dismiss()
        // TODO [REDACTED_TASK_KEY]: send the Blockaid sheet Continue anyway event once its name is in Amplitude
        modelScope.launch {
            confirmBuyback(userWallet = flagged.userWallet, prepared = flagged.prepared, offer = flagged.offer)
        }
    }

    private suspend fun confirmBuyback(
        userWallet: UserWallet,
        prepared: PreparedBuyback,
        offer: CollectibleBuybackOffer,
    ) {
        buybackCollectibleUseCase.confirm(userWallet, prepared).fold(
            ifLeft = { error -> onBuybackFailed(error, offer) },
            ifRight = { onBuybackSucceeded(offer) },
        )
    }

    private fun loadCard() {
        modelScope.launch {
            getNftDetailsUseCase(
                userWalletId = params.userWalletId,
                nftAddress = params.nftAddress,
                ownership = params.ownership,
            ).fold(
                ifLeft = { error ->
                    TangemLogger.e("Unable to load a collectible", error.cause)
                    closeWithError()
                },
                ifRight = ::showCard,
            )
        }
    }

    private fun showCard(item: CollectibleInventoryItem) {
        buyback.value = item.buybackOffer?.let(BuybackState::Available) ?: BuybackState.Unavailable
        nft.value = item.nft
        preloadCase(item.nft)
    }

    private suspend fun onBuybackSucceeded(offer: CollectibleBuybackOffer) {
        removeFromInventoryUseCase(userWalletId = params.userWalletId, nftAddress = params.nftAddress)
            .onLeft { error -> TangemLogger.e("Unable to remove a sold collectible", error.cause) }

        showSnackbar(
            resourceReference(
                id = R.string.collectibles_open_pack_sell_back_success,
                formatArgs = wrappedList(offer.amount.formatUsd()),
            ),
        )
        router.pop()
    }

    private suspend fun onBuybackFailed(error: BuybackError, offer: CollectibleBuybackOffer) {
        when (error) {
            BuybackError.Cancelled, BuybackError.CardRefused -> buyback.value = BuybackState.Available(offer)
            BuybackError.Unexpected -> {
                buyback.value = BuybackState.Available(offer)
                showSnackbar(resourceReference(R.string.unexpected_error_description))
            }
            // The sale may have landed, so the offer is asked for once more instead of being re-offered at once
            BuybackError.NotConfirmed -> {
                showSnackbar(resourceReference(R.string.common_something_went_wrong))
                val currentOffer = getBuybackOfferUseCase(params.userWalletId, params.nftAddress)
                    .onLeft { recheckError ->
                        TangemLogger.e("Unable to recheck the buyback offer", recheckError.cause)
                    }
                    .getOrElse { offer }
                buyback.value = currentOffer?.let(BuybackState::Available) ?: BuybackState.Unavailable
            }
        }
    }

    private fun isBuybackRunning(): Boolean = buyback.value is BuybackState.InProgress

    private data class PendingBuyback(
        val userWallet: UserWallet,
        val prepared: PreparedBuyback,
        val offer: CollectibleBuybackOffer,
    )

    private fun closeWithError() {
        showSnackbar(resourceReference(R.string.common_something_went_wrong))
        router.pop()
    }

    private fun showSnackbar(message: TextReference) {
        messageSender.send(SnackbarMessage(message = message))
    }

    /** Preloads both faces; the starting aspect comes from the thumbnail, most likely cached already by the tile. */
    private fun preloadCase(nft: CollectibleNft) {
        imagePreloader.preload(nft.images.front)
        imagePreloader.preload(nft.images.back)
        val thumbnailLoad = imagePreloader.preload(nft.images.thumbnail)

        modelScope.launch {
            val thumbnail = withTimeoutOrNull(100.milliseconds) { thumbnailLoad.job.await() }
            cardAspect.value = (thumbnail as? SuccessResult)?.drawable
                ?.takeIf { it.intrinsicWidth > 0 && it.intrinsicHeight > 0 }
                ?.let { it.intrinsicHeight.toFloat() / it.intrinsicWidth }
                ?: DEFAULT_CARD_ASPECT
        }
    }
}