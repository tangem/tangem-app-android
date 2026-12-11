package com.tangem.features.tangempay.card.details

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.features.tangempay.card.delivery.TangemPayDeliveryLineUM
import com.tangem.features.tangempay.card.gpay.AddToGoogleWalletButtonState
import com.tangem.features.tangempay.card.gpay.AddToWalletBlockState
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal data class TangemPayCardPageUM(
    val settings: ImmutableList<TangemPayCardPageSetting>,
    val onBackClick: () -> Unit,
    val dailyLimitState: TangemPayDailyLimitBlockState,
    val addToWalletBlockState: AddToWalletBlockState? = null,
    val addToGoogleWalletButtonState: AddToGoogleWalletButtonState? = null,
    val isAddedToGoogleWallet: Boolean = false,
    val cardState: TangemPayCardState = TangemPayCardState.Active,
    val delivery: TangemPayCardDeliveryUM? = null,
    val actionsMenu: TangemMenu.UiState? = null,
    val payMenu: TangemMenu.UiState? = null,
)

@Immutable
internal sealed interface TangemPayCardDeliveryUM {

    data object Issuing : TangemPayCardDeliveryUM

    data class OnItsWay(
        val description: TangemPayDeliveryLineUM?,
        val onGotCardClick: () -> Unit,
    ) : TangemPayCardDeliveryUM
}

@Immutable
internal data class TangemPayCardPageSetting(
    val id: Id,
    val title: TextReference,
    val isLoading: Boolean = false,
    val isEnabled: Boolean = true,
    val testTag: String? = null,
    val onClick: () -> Unit,
    @param:DrawableRes val iconRes: Int,
    val iconVector: ImageVector? = null,
) {

    enum class Id {
        Details, Freeze, ChangePin, Actions
    }
}