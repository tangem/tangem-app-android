package com.tangem.features.tokenreceive.ui.state

import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperExchangeIconUM

internal data class HowToReceiveUM(
    val icon: ReceiveHelperExchangeIconUM,
    val onClick: () -> Unit,
)