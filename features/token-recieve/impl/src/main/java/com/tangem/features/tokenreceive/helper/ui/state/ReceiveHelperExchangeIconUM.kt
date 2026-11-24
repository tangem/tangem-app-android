package com.tangem.features.tokenreceive.helper.ui.state

import androidx.compose.runtime.Immutable

@Immutable
internal sealed interface ReceiveHelperExchangeIconUM {

    data class Letter(val letter: String) : ReceiveHelperExchangeIconUM

    data object More : ReceiveHelperExchangeIconUM
}