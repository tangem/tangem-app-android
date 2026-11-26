package com.tangem.features.onramp.main.entity

import androidx.compose.runtime.Immutable
import com.tangem.common.ui.notifications.MessageBannerUM
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.TextReference

@Immutable
internal sealed interface OnrampMainComponentUM {

    val topBarConfig: OnrampMainTopBarUM
    val errorNotification: NotificationUM?

    val buyNotSupportedMessage: MessageBannerUM?
    val regionRestrictionMessage: TangemMessageBanner.State?

    data class InitialLoading(
        override val topBarConfig: OnrampMainTopBarUM,
        override val errorNotification: NotificationUM?,
        override val buyNotSupportedMessage: MessageBannerUM? = null,
        override val regionRestrictionMessage: TangemMessageBanner.State? = null,
    ) : OnrampMainComponentUM

    data class Content(
        override val topBarConfig: OnrampMainTopBarUM,
        override val errorNotification: NotificationUM?,
        val amountBlockState: OnrampAmountBlockUM,
        val offersBlockState: OnrampOffersBlockUM,
        val onrampAmountButtonUMState: OnrampAmountButtonUMState,
        override val buyNotSupportedMessage: MessageBannerUM? = null,
        override val regionRestrictionMessage: TangemMessageBanner.State? = null,
    ) : OnrampMainComponentUM
}

internal data class OnrampMainTopBarUM(
    val title: TextReference,
    val subtitle: TextReference,
    val startButtonUM: TopAppBarButtonUM,
    val endButtonUM: TopAppBarButtonUM?,
    val countryButtonUM: OnrampCountryButtonUM? = null,
)

internal data class OnrampCountryButtonUM(
    val flagUrl: String?,
    val countryName: String? = null,
    val isEnabled: Boolean,
    val onClick: () -> Unit,
)