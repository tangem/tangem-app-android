package com.tangem.features.collectibles.impl.machinedetails.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.features.collectibles.impl.common.ui.CollectiblesNftTile
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM

@Composable
internal fun CollectiblesPrizeCard(state: CollectiblesMachineDetailsUM.PrizeUM, modifier: Modifier = Modifier) {
    CollectiblesNftTile(
        imageUrl = state.imageUrl,
        grade = state.grade,
        title = state.title,
        subtitle = state.value,
        onClick = state.onClick,
        modifier = modifier,
    )
}