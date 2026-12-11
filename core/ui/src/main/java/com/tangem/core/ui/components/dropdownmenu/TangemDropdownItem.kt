package com.tangem.core.ui.components.dropdownmenu

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.themedColor
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.PopUpMenuTestTags

@Deprecated(
    "Use TangemMenu.Item inside the DS3 TangemMenu, or TangemMenu.UiState.Item with the state-based TangemMenu",
)
@Suppress("ComposableEventParameterNaming")
@Composable
fun TangemDropdownItem(item: TangemDropdownMenuItem, dismissParent: () -> Unit, modifier: Modifier = Modifier) {
    val textColor = if (item.isEnabled) {
        item.textColor.resolveReference()
    } else {
        TangemTheme.colors3.text.secondary
    }
    Text(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (item.isEnabled) {
                    Modifier.clickable {
                        dismissParent()
                        item.onClick()
                    }
                } else {
                    Modifier
                },
            )
            .padding(vertical = 8.dp, horizontal = 16.dp)
            .testTag(PopUpMenuTestTags.BUTTON),
        text = item.title.resolveReference(),
        style = TangemTheme.typography.button.copy(color = textColor),
    )
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TokenDetailsAppBarDropdownItem() {
    TangemThemePreview {
        TangemDropdownItem(
            modifier = Modifier.background(TangemTheme.colors3.bg.secondary),
            dismissParent = {},
            item = TangemDropdownMenuItem(
                title = TextReference.Res(id = R.string.token_details_hide_token),
                textColor = themedColor { TangemTheme.colors3.text.accent.red },
                onClick = { },
            ),
        )
    }
}