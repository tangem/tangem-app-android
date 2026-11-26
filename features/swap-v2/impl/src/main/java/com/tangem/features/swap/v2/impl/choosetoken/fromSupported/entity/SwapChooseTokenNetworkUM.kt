package com.tangem.features.swap.v2.impl.choosetoken.fromSupported.entity

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.features.managetokens.entity.NetworkLabelUM
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.ImmutableList

internal data class SwapChooseTokenNetworkUM(
    val bottomSheetConfig: TangemBottomSheetConfig,
)

@Immutable
internal sealed class SwapChooseTokenNetworkContentUM : TangemBottomSheetConfigContent {

    abstract val messageContent: MessageBottomSheetUM

    data class Loading(
        override val messageContent: MessageBottomSheetUM,
    ) : SwapChooseTokenNetworkContentUM()

    /** States shown as a message instead of the network list */
    sealed interface Message {
        val messageModal: MessageModalUM
    }

    data class Error(
        override val messageContent: MessageBottomSheetUM,
        @RemoveWithToggle(
            toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
            description = "Replace messageContent with it",
        )
        override val messageModal: MessageModalUM,
    ) : SwapChooseTokenNetworkContentUM(), Message

    /**
     * Token has no networks available for Send with Swap, but the pair is available in the regular Swap flow.
     * Informs the user (rendered like [Error], with a different message).
     */
    data class SwapAvailable(
        override val messageContent: MessageBottomSheetUM,
        @RemoveWithToggle(
            toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
            description = "Replace messageContent with it",
        )
        override val messageModal: MessageModalUM,
    ) : SwapChooseTokenNetworkContentUM(), Message

    data class Content(
        override val messageContent: MessageBottomSheetUM,
        val swapNetworks: ImmutableList<SwapChooseNetworkUM>,
    ) : SwapChooseTokenNetworkContentUM()
}

internal data class SwapChooseNetworkUM(
    val title: TextReference,
    val subtitle: TextReference,
    @DrawableRes val iconResId: Int,
    val hasFixedRate: Boolean,
    val isMainNetwork: Boolean,
    val onNetworkClick: () -> Unit,
    /** Rank badge or token standard shown next to the network name in the DS3 modal */
    val label: NetworkLabelUM? = null,
)