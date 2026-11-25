package com.tangem.features.tokenreceive.helper.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds.image.TangemIcon
import com.tangem.core.ui.ds.image.TangemIconUM
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_dots_horizontal_20
import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperExchangeIconUM

@Composable
internal fun ReceiveHelperExchangeIcon(icon: ReceiveHelperExchangeIconUM, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(TangemTheme.colors3.bg.transparent.primary),
        contentAlignment = Alignment.Center,
    ) {
        when (icon) {
            is ReceiveHelperExchangeIconUM.Logo -> Image(
                imageVector = icon.imageVector,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
            ReceiveHelperExchangeIconUM.More -> TangemIcon(
                TangemIconUM.Icon(
                    imageVector = Icons.ic_dots_horizontal_20,
                    tintReference = { TangemTheme.colors3.icon.secondary },
                ),
            )
        }
    }
}