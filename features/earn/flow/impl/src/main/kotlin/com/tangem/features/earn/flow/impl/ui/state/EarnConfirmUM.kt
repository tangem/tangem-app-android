package com.tangem.features.earn.flow.impl.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.earn.api.ui.EarnRowUM
import kotlinx.collections.immutable.ImmutableList

/** [amountCrypto] and [amountFiat] show the amount that goes into the protocol, after the fee is deducted. */
internal data class EarnConfirmUM(
    val title: TextReference,
    val icons: EarnIconsUM,
    val amountFiat: TextReference,
    val amountCrypto: TextReference,
    val rows: ImmutableList<EarnRowUM>,
    val notice: TextReference?,
    val notifications: ImmutableList<NotificationUM>,
    val legal: EarnLegalUM?,
    val stepLabel: TextReference?,
    val primary: TangemButtonUM,
    val isHoldToConfirm: Boolean = false,
)

@Immutable
internal sealed interface EarnLegalUM {

    val onClick: (String) -> Unit

    data class Documents(
        val termsOfUseUrl: String,
        val privacyPolicyUrl: String,
        override val onClick: (String) -> Unit,
    ) : EarnLegalUM

    /** [caption] names the title of every link, which opens its url */
    data class Agreement(
        val caption: TextReference,
        val links: ImmutableList<EarnLegalLinkUM>,
        override val onClick: (String) -> Unit,
    ) : EarnLegalUM
}

internal data class EarnLegalLinkUM(val title: TextReference, val url: String)