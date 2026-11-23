package com.tangem.features.tokenreceive.helper.ui.state

import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList

internal data class ChooseExchangeUM(val items: ImmutableList<ChooseExchangeItemUM>)

internal data class ChooseExchangeItemUM(
    val title: TextReference,
    val icon: ReceiveHelperExchangeIconUM,
    val onClick: () -> Unit,
)