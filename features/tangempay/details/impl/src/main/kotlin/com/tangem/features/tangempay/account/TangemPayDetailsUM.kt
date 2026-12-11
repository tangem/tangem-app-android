package com.tangem.features.tangempay.account

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayCardType
import com.tangem.features.tangempay.card.delivery.TangemPayDeliveryLineUM
import com.tangem.features.tangempay.card.delivery.deliveryLineOf
import kotlinx.collections.immutable.ImmutableList

internal data class TangemPayDetailsUM(
    val topBarConfig: TangemPayDetailsTopBarConfig,
    val pullToRefreshConfig: PullToRefreshConfig,
    val balanceBlockState: TangemPayDetailsBalanceBlockState,
    val isBalanceHidden: Boolean,
    val messageBanner: MessageBannerUM?,
    val cashbackBlockState: CashbackBlockUM? = null,
    val bankTransferOnrampBanner: MessageBannerUM? = null,
    val kycAdditionalInfoBanner: MessageBannerUM? = null,
)

@Immutable
internal data class MessageBannerUM(
    val state: TangemMessageBanner.State,
    val onClose: (() -> Unit)? = null,
)

@Immutable
internal sealed interface CashbackBlockUM {

    data class Widget(
        val title: TextReference,
        val isNegative: Boolean,
        val onClick: () -> Unit,
    ) : CashbackBlockUM

    data class DeactivatedBanner(
        val onGotIt: () -> Unit,
    ) : CashbackBlockUM

    data class Error(
        val onReload: () -> Unit,
        val isReloading: Boolean,
    ) : CashbackBlockUM
}

internal enum class TangemPayAction { AddFunds, Withdraw }

@Immutable
internal data class TangemPayActionButtonUM(
    val action: TangemPayAction,
    val text: TextReference,
    val icon: TangemIconUM,
    val onClick: () -> Unit,
    val isEnabled: Boolean,
)

@Immutable
internal sealed class TangemPayDetailsBalanceBlockState {

    abstract val actionButtons: ImmutableList<TangemPayActionButtonUM>
    abstract val cardsBlockState: CardsBlockState?

    data class Loading(
        override val actionButtons: ImmutableList<TangemPayActionButtonUM>,
        override val cardsBlockState: CardsBlockState?,
    ) : TangemPayDetailsBalanceBlockState()

    data class Content(
        override val actionButtons: ImmutableList<TangemPayActionButtonUM>,
        override val cardsBlockState: CardsBlockState?,
        val fiatBalance: TextReference,
        val isBalanceFlickering: Boolean,
        val isNegative: Boolean,
        val isInactive: Boolean,
        val isMuted: Boolean = false,
    ) : TangemPayDetailsBalanceBlockState()

    data class Error(
        override val actionButtons: ImmutableList<TangemPayActionButtonUM>,
        override val cardsBlockState: CardsBlockState?,
        val isInactive: Boolean,
    ) : TangemPayDetailsBalanceBlockState()

    data class CardsBlockState(
        val cards: ImmutableList<Card>,
        val onAddCardClick: () -> Unit,
        val isAddCardEnabled: Boolean,
        val progressBanner: CardsProgressBannerUM? = null,
    )

    data class Card(
        val id: String,
        val lastDigits: String,
        val imageUrl: String?,
        val cardType: TangemPayCardType,
        val onClick: () -> Unit,
        val state: TangemPayCardUiState,
        val isFrozen: Boolean,
        val isEnabled: Boolean,
    )
}

internal enum class TangemPayCardUiState {
    Active,
    InProgress,
}

@Immutable
internal sealed interface CardsProgressBannerUM {

    data object Issuing : CardsProgressBannerUM

    data object Reissuing : CardsProgressBannerUM

    data object Activating : CardsProgressBannerUM

    data class Delivering(
        val cardId: String,
        val description: TangemPayDeliveryLineUM,
        val onActivateClick: () -> Unit,
    ) : CardsProgressBannerUM

    data object DeliveringMultiple : CardsProgressBannerUM

    data object PlasticIssuing : CardsProgressBannerUM
}

internal fun TangemPayDetailsUM.withDeliveryLines(deliveryLines: Map<String, TextReference>): TangemPayDetailsUM {
    val cardsBlockState = balanceBlockState.cardsBlockState ?: return this
    val banner = cardsBlockState.progressBanner as? CardsProgressBannerUM.Delivering ?: return this
    val updatedCardsBlockState = cardsBlockState.copy(
        progressBanner = banner.copy(description = deliveryLines.deliveryLineOf(banner.cardId)),
    )
    return copy(balanceBlockState = balanceBlockState.withCardsBlockState(updatedCardsBlockState))
}

private fun TangemPayDetailsBalanceBlockState.withCardsBlockState(
    cardsBlockState: TangemPayDetailsBalanceBlockState.CardsBlockState,
): TangemPayDetailsBalanceBlockState = when (this) {
    is TangemPayDetailsBalanceBlockState.Loading -> copy(cardsBlockState = cardsBlockState)
    is TangemPayDetailsBalanceBlockState.Content -> copy(cardsBlockState = cardsBlockState)
    is TangemPayDetailsBalanceBlockState.Error -> copy(cardsBlockState = cardsBlockState)
}

internal fun TangemPayCardState.toUiState(): TangemPayCardUiState = when (this) {
    TangemPayCardState.Active -> TangemPayCardUiState.Active
    TangemPayCardState.Issuing,
    TangemPayCardState.Reissuing,
    TangemPayCardState.Closing,
    TangemPayCardState.Delivering,
    TangemPayCardState.Activating,
    -> TangemPayCardUiState.InProgress
}