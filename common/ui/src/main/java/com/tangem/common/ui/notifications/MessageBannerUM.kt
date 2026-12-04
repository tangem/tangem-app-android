package com.tangem.common.ui.notifications

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.TextReference

/**
 * A notification rendered with the DS3 [TangemMessageBanner] by [MessageBanner].
 *
 * @param isIconTrailing Ignored while [onCloseClick] is set: the close button owns the end slot.
 */
@Immutable
data class MessageBannerUM(
    val id: String,
    val title: TextReference,
    val variant: TangemMessageBanner.Variant,
    val description: TextReference? = null,
    val shouldShowGlowRing: Boolean = true,
    val icon: TangemIconUM? = null,
    val iconSize: Dp = 28.dp,
    val isIconTrailing: Boolean = false,
    val contentAlign: TangemMessageBanner.ContentAlign = TangemMessageBanner.ContentAlign.Start,
    val secondaryButton: TangemMessageBanner.Button? = null,
    val primaryButton: TangemMessageBanner.Button? = null,
    val onClick: (() -> Unit)? = null,
    val onCloseClick: (() -> Unit)? = null,
)