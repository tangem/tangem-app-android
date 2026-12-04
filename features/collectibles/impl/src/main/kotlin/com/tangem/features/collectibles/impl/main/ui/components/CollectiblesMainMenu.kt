package com.tangem.features.collectibles.impl.main.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.util.fastForEach
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_dots_vertical_20
import com.tangem.features.collectibles.impl.main.ui.preview.CollectiblesMainPreviewData
import com.tangem.features.collectibles.impl.main.ui.state.CollectiblesMainUM

@Composable
internal fun CollectiblesMainMenu(menu: CollectiblesMainUM.MenuUM, modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        TangemButton(
            variant = TangemButton.Variant.Material,
            size = TangemButton.Size.X11,
            iconStart = TangemIconUM.Icon(imageVector = Icons.ic_dots_vertical_20),
            onClick = menu.onMenuClick,
        )
        // Closes the menu immediately, so its close animation doesn't overlay the opening screen
        var isMenuShown by remember { mutableStateOf(true) }
        LaunchedEffect(menu.isShown) { if (menu.isShown) isMenuShown = true }

        if (isMenuShown) {
            TangemMenu(isExpanded = menu.isShown, onDismissRequest = menu.onDismiss) {
                menu.items.fastForEach { item ->
                    if (item.hasDividerAbove) TangemMenu.Divider()
                    TangemMenu.Item(
                        label = item.title,
                        iconStart = item.icon,
                        onClick = {
                            isMenuShown = false
                            item.onClick()
                        },
                    )
                }
            }
        }
    }
}

@Preview(widthDp = 360, heightDp = 400, showBackground = true)
@Preview(widthDp = 360, heightDp = 400, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CollectiblesMainMenuPreview() {
    TangemThemePreviewRedesign {
        CollectiblesMainMenu(menu = CollectiblesMainPreviewData.menuShown.menu)
    }
}