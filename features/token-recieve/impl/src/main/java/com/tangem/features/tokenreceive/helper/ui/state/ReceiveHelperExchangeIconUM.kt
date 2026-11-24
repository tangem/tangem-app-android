package com.tangem.features.tokenreceive.helper.ui.state

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

@Immutable
internal sealed interface ReceiveHelperExchangeIconUM {

    data class Logo(val imageVector: ImageVector) : ReceiveHelperExchangeIconUM

    data object More : ReceiveHelperExchangeIconUM
}