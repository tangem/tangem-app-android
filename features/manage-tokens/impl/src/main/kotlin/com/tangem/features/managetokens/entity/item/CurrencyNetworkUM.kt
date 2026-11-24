package com.tangem.features.managetokens.entity.item

import com.tangem.domain.models.network.Network
import com.tangem.features.managetokens.entity.NetworkLabelUM

/** @property label rank badge or token standard shown next to the network name; `null` shows nothing */
internal data class CurrencyNetworkUM(
    val network: Network,
    val name: String,
    val type: String,
    val currencySymbol: String,
    val iconResId: Int,
    val isMainNetwork: Boolean,
    val onLongClick: () -> Unit,
    val label: NetworkLabelUM? = null,
    override val isSelected: Boolean,
    override val onSelectedStateChange: (Boolean) -> Unit,
) : SelectableItemUM {

    override val id: String = network.rawId
}