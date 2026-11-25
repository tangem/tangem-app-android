package com.tangem.features.managetokens.entity

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.domain.managetokens.model.NetworkRank
import com.tangem.features.managetokens.api.R
import com.tangem.lib.crypto.BlockchainUtils

/** Label shown next to a network name in network lists */
@Immutable
sealed interface NetworkLabelUM {

    data class Badge(val badge: TangemBadgeUM) : NetworkLabelUM

    /** Token standard name (ERC20, BEP20, …) — a protocol name, never localized */
    data class Text(val text: String) : NetworkLabelUM
}

/** The rank badge; a network without one shows its token standard, or nothing */
fun NetworkRank.toNetworkLabelUM(networkId: String): NetworkLabelUM? {
    toBadgeUM()?.let { badge -> return NetworkLabelUM.Badge(badge) }
    return BlockchainUtils.getTokenStandardName(networkId)?.let(NetworkLabelUM::Text)
}

@Composable
fun NetworkLabel(label: NetworkLabelUM?, modifier: Modifier = Modifier) {
    when (label) {
        is NetworkLabelUM.Badge -> TangemBadge(
            modifier = modifier,
            text = label.badge.text,
            variant = label.badge.variant,
            status = label.badge.status,
            size = label.badge.size,
            iconStart = label.badge.iconStart,
            iconEnd = label.badge.iconEnd,
            contentDescription = label.badge.contentDescription,
        )
        is NetworkLabelUM.Text -> Text(
            modifier = modifier,
            text = label.text,
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
        )
        null -> Unit
    }
}

private fun NetworkRank.toBadgeUM(): TangemBadgeUM? = when (this) {
    NetworkRank.FEATURED -> TangemBadgeUM(
        text = resourceReference(R.string.manage_tokens_network_featured_tag),
        status = TangemBadge.Status.Warning,
        size = TangemBadge.Size.X4,
    )
    NetworkRank.POPULAR -> TangemBadgeUM(
        text = resourceReference(R.string.manage_tokens_network_popular_tag),
        status = TangemBadge.Status.Violet,
        size = TangemBadge.Size.X4,
    )
    NetworkRank.MAIN -> TangemBadgeUM(
        text = resourceReference(R.string.manage_tokens_network_main_tag),
        status = TangemBadge.Status.Info,
        size = TangemBadge.Size.X4,
    )
    NetworkRank.MAIN_L2 -> TangemBadgeUM(
        text = resourceReference(R.string.manage_tokens_network_main_l2_tag),
        status = TangemBadge.Status.Info,
        size = TangemBadge.Size.X4,
    )
    NetworkRank.OTHER -> null
}