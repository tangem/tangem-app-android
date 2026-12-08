package com.tangem.features.earn.flow.impl.ui.state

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

internal data class EarnLegalUM(
    val termsOfUseUrl: String,
    val privacyPolicyUrl: String,
    val onClick: (String) -> Unit,
)