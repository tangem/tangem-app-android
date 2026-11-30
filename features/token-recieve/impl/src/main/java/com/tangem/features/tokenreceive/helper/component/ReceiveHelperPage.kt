package com.tangem.features.tokenreceive.helper.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal interface ReceiveHelperPage {

    @Composable
    fun Content(contentPadding: PaddingValues, modifier: Modifier)
}