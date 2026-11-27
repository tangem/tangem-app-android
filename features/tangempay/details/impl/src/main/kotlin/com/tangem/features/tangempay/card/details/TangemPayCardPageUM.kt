package com.tangem.features.tangempay.card.details

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.features.tangempay.card.gpay.AddToGoogleWalletButtonState
import com.tangem.features.tangempay.card.gpay.AddToWalletBlockState
import com.tangem.features.tangempay.common.TangemPayDropDownItemUM
import com.tangem.utils.annotations.RemoveWithToggle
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
    val menuItems: ImmutableList<TangemPayDropDownItemUM>,
    val delivery: TangemPayCardDeliveryUM? = null,
    @RemoveWithToggle(
        toggleName = "AND_19696_PAY_PLASTIC_ON_ITS_WAY_ENABLED",
        description = "prod layout joins the status title and description and centres them in the free space",
    )
    val isProgressStatusUnderCard: Boolean = false,
    val actionsMenu: TangemMenu.UiState? = null,
    val payMenu: TangemMenu.UiState? = null,
)

@Immutable
internal sealed interface TangemPayCardDeliveryUM {

    val onContactSupportClick: (() -> Unit)?

    @RemoveWithToggle(
        toggleName = "AND_19696_PAY_PLASTIC_ON_ITS_WAY_ENABLED",
        description = "prod delivery layout with the email line and Activate card",
    )
    data class Legacy(
        val email: String,
        override val onContactSupportClick: () -> Unit,
        val onActivateCardClick: () -> Unit,
    ) : TangemPayCardDeliveryUM

    data class Issuing(override val onContactSupportClick: (() -> Unit)?) : TangemPayCardDeliveryUM

    data class OnItsWay(
        override val onContactSupportClick: (() -> Unit)?,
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