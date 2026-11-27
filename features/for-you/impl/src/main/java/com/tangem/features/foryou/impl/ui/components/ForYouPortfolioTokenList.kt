package com.tangem.features.foryou.impl.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds.image.TangemDeviceIcon
import com.tangem.core.ui.ds2.row.*
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.features.foryou.impl.entity.ForYouWalletHeaderUM

@Composable
internal fun WalletNameRow(header: ForYouWalletHeaderUM, modifier: Modifier = Modifier) {
    TangemRow(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 8.dp),
        includeInnerPaddings = false,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        subtitleSlot = {
            TangemRowText(
                modifier = Modifier.align(Alignment.CenterVertically),
                text = header.name.resolveReference(),
                role = TangemRowTextRole.Subtitle,
            )
            TangemDeviceIcon(
                state = header.deviceIcon,
                modifier = Modifier.size(20.dp),
            )
        },
    )
}