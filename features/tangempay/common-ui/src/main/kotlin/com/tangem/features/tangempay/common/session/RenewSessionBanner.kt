package com.tangem.features.tangempay.common.session

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_warning_20_filled
import com.tangem.core.ui.R as CoreUiR

fun createRenewSessionBannerState(onRenewClick: () -> Unit, isColdWallet: Boolean): TangemMessageBanner.State =
    TangemMessageBanner.State(
        title = resourceReference(R.string.tangempay_sync_needed_title),
        variant = TangemMessageBanner.Variant.Light,
        description = resourceReference(R.string.tangempay_sync_needed_body),
        primaryButton = TangemMessageBanner.Button(
            text = resourceReference(R.string.tangempay_sync_needed_button),
            onClick = onRenewClick,
            iconEnd = TangemIconUM.Icon(
                iconRes = CoreUiR.drawable.ic_tangem_24,
                tintReference = { TangemTheme.colors3.icon.inverse.primary },
            ).takeIf { isColdWallet },
        ),
        iconStart = TangemIconUM.Icon(
            imageVector = Icons.ic_warning_20_filled,
            tintReference = { TangemTheme.colors3.icon.status.warning },
        ),
    )

fun TangemMessageBanner.State.withRenewSessionProgress(isLoading: Boolean): TangemMessageBanner.State {
    val renewButton = primaryButton ?: return this
    return copy(primaryButton = renewButton.copy(isLoading = isLoading))
}