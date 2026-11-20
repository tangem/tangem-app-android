package com.tangem.features.tokenreceive.helper.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.ui.ChooseExchangeContent

internal class ChooseExchangeComponent(
    private val onExchangeClick: (ReceiveHelperExchange) -> Unit,
) : ComposableContentComponent {

    @Composable
    override fun Content(modifier: Modifier) {
        ChooseExchangeContent(onExchangeClick = onExchangeClick, modifier = modifier)
    }
}