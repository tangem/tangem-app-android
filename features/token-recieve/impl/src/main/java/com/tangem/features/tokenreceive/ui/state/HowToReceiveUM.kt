package com.tangem.features.tokenreceive.ui.state

import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperExchangeIconUM
import kotlinx.collections.immutable.ImmutableList

internal data class HowToReceiveUM(
    val icons: ImmutableList<ReceiveHelperExchangeIconUM>,
    val onClick: () -> Unit,
)