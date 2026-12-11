package com.tangem.features.hotwallet.forgetwallet.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.PrimaryButton
import com.tangem.core.ui.components.appbar.TangemTopAppBar
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.features.hotwallet.forgetwallet.entity.ForgetWalletUM
import com.tangem.core.ui.R as CoreUiR

@Suppress("LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgetWalletContent(state: ForgetWalletUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(TangemTheme.colors3.bg.primary)
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        TangemTopAppBar(
            modifier = Modifier.statusBarsPadding(),
            startButton = TopAppBarButtonUM.Back(state.onBackClick),
            title = TextReference.EMPTY,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            Icon(
                painter = painterResource(CoreUiR.drawable.ic_attention_72),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.accent.red,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = stringResourceSafe(R.string.common_attention),
                style = TangemTheme.typography.h2,
                color = TangemTheme.colors3.text.primary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = state.description.resolveReference(),
                style = TangemTheme.typography.body1,
                color = TangemTheme.colors3.text.secondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
        Spacer(modifier = Modifier.height(48.dp))
        CheckboxItem(
            modifier = Modifier.padding(horizontal = 16.dp),
            checked = state.isCheckboxChecked,
            onCheckedChange = state.onCheckboxClick,
            text = state.checkboxText.resolveReference(),
        )
        Spacer(modifier = Modifier.height(32.dp))
        PrimaryButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            text = state.buttonText.resolveReference(),
            onClick = state.onForgetWalletClick,
            enabled = state.isForgetButtonEnabled,
            showProgress = state.isInProgress,
        )
    }
}

@Composable
private fun CheckboxItem(checked: Boolean, onCheckedChange: () -> Unit, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = { onCheckedChange() },
            )
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        IconToggleButton(
            checked = checked,
            onCheckedChange = { onCheckedChange() },
        ) {
            AnimatedContent(
                targetState = checked,
                label = "Update checked state",
            ) { isChecked ->
                Icon(
                    painter = painterResource(
                        if (isChecked) {
                            CoreUiR.drawable.ic_accepted_20
                        } else {
                            CoreUiR.drawable.ic_unticked_20
                        },
                    ),
                    contentDescription = null,
                    tint = if (isChecked) {
                        TangemTheme.colors.control.checked
                    } else {
                        TangemTheme.colors3.icon.secondary
                    },
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            style = TangemTheme.typography.body2,
            color = TangemTheme.colors3.text.primary,
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewForgetWalletContent() {
    TangemThemePreview {
        ForgetWalletContent(
            state = ForgetWalletUM(
                onBackClick = {},
                description = resourceReference(R.string.hw_remove_wallet_attention_description),
                checkboxText = resourceReference(R.string.hw_remove_wallet_warning_access),
                buttonText = resourceReference(R.string.hw_remove_wallet_action_forget_title),
                isCheckboxChecked = false,
                onCheckboxClick = {},
                onForgetWalletClick = {},
                isForgetButtonEnabled = false,
            ),
        )
    }
}