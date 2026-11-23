package com.tangem.features.collectibles.impl.inventory.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.collectibles.impl.common.ui.CollectiblesNftTile
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM
import com.tangem.features.collectibles.impl.inventory.ui.preview.CollectiblesInventoryPreviewData

@Composable
internal fun CollectiblesInventoryCard(state: CollectiblesInventoryUM.ItemUM.Card, modifier: Modifier = Modifier) {
    CollectiblesNftTile(
        imageUrl = state.imageUrl,
        grade = state.grade,
        title = state.title,
        subtitle = state.price,
        onClick = state.onClick,
        endBadge = state.timeLeft,
        modifier = modifier,
    )
}

@Preview(widthDp = 180, showBackground = true)
@Preview(widthDp = 180, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CollectiblesInventoryCardPreview(
    @PreviewParameter(CollectiblesInventoryCardPreviewProvider::class) state: CollectiblesInventoryUM.ItemUM.Card,
) {
    TangemThemePreviewRedesign {
        CollectiblesInventoryCard(state = state)
    }
}

private class CollectiblesInventoryCardPreviewProvider :
    PreviewParameterProvider<CollectiblesInventoryUM.ItemUM.Card> {

    override val values = sequenceOf(
        CollectiblesInventoryPreviewData.expiredCard,
        CollectiblesInventoryPreviewData.underMinuteCard,
        CollectiblesInventoryPreviewData.minutesCard,
        CollectiblesInventoryPreviewData.hoursCard,
        CollectiblesInventoryPreviewData.collectionCard,
    )
}