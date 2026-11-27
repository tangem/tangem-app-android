package com.tangem.features.commonfeatures.impl.addtoportfolio.ui.state

import com.tangem.core.ui.components.rows.model.BlockchainRowUM
import com.tangem.features.managetokens.entity.NetworkLabelUM
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** @property rows DS3 rows in display order; empty while the networks ranking redesign is off */
data class ChooseNetworkUM(
    val networks: ImmutableList<BlockchainRowUM>,
    val onNetworkClick: (BlockchainRowUM) -> Unit,
    @RemoveWithToggle(
        toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
        description = "Replaces networks",
    )
    val rows: ImmutableList<NetworkRowUM> = persistentListOf(),
) {

    /**
     * @property label rank badge or token standard shown next to the network name; `null` shows nothing
     * @property isChecked whether this network is the one already picked; only the picked row shows a checkmark
     */
    data class NetworkRowUM(
        val network: BlockchainRowUM,
        val label: NetworkLabelUM?,
        val isChecked: Boolean,
    )
}