package com.tangem.store.features.cardsettings.impl.resetcard.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.*
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.ResetCardScreenTestTags
import com.tangem.store.features.cardsettings.impl.common.DetailsMainButton
import com.tangem.store.features.cardsettings.impl.common.SettingsScreensScaffold
import kotlinx.collections.immutable.persistentListOf
import com.tangem.store.features.cardsettings.impl.resetcard.ui.state.ResetCardUM
import com.tangem.core.ui.R as CoreUiR
import com.tangem.store.features.cardsettings.impl.resetcard.ui.state.ResetCardUM.Dialog as ResetCardDialog

@Composable
internal fun ResetCardScreen(state: ResetCardUM, onBackClick: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onBackClick)

    SettingsScreensScaffold(
        onBackClick = onBackClick,
        modifier = modifier,
        content = {
            ResetCardView(state = state)
        },
    )

    when (val dialog = state.dialog) {
        is ResetCardDialog.StartReset,
        is ResetCardDialog.ContinueReset,
        is ResetCardDialog.InterruptedReset,
        -> CommonResetDialog(dialog = dialog)
        is ResetCardDialog.CompletedReset -> CompletedResetDialog(dialog = dialog)
        null -> Unit
    }
}

@Composable
private fun ResetCardView(state: ResetCardUM) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState) // set scrollState after fillMaxSize
            .padding(horizontal = 20.dp),
    ) {
        Title()
        SpacerH24()
        AlertImage()
        SpacerH24()
        Subtitle()
        SpacerH16()
        Description(text = state.descriptionText)
        SpacerH12()
        Conditions(state)
        DynamicSpacer(scrollState = scrollState)
        SpacerH16()
        ResetButton(enabled = state.isResetButtonEnabled, onResetButtonClick = state.onResetButtonClick)
        SpacerH16()
    }
}

@Composable
private fun Title() {
    Text(
        text = stringResourceSafe(id = R.string.card_settings_reset_card_to_factory),
        style = TangemTheme.typography.h1,
        color = TangemTheme.colors3.text.primary,
        modifier = Modifier.testTag(ResetCardScreenTestTags.TITLE),
    )
}

@Composable
private fun AlertImage() {
    Image(
        painter = painterResource(id = CoreUiR.drawable.img_alert_80),
        contentDescription = null,
        modifier = Modifier
            .size(80.dp)
            .testTag(ResetCardScreenTestTags.ATTENTION_IMAGE),
    )
}

@Composable
private fun Subtitle() {
    Text(
        text = stringResourceSafe(id = R.string.common_attention),
        style = TangemTheme.typography.h3,
        color = TangemTheme.colors3.text.primary,
        modifier = Modifier.testTag(ResetCardScreenTestTags.SUBTITLE),
    )
}

@Composable
private fun Description(text: TextReference) {
    Text(
        text = text.resolveReference(),
        style = TangemTheme.typography.body1,
        color = TangemTheme.colors3.text.secondary,
        modifier = Modifier.testTag(ResetCardScreenTestTags.DESCRIPTION),
    )
}

@Composable
private fun Conditions(state: ResetCardUM) {
    state.warningsToShow.forEach { warning ->
        ConditionCheckBox(
            checkedState = warning.isChecked,
            onCheckedChange = { state.onToggleWarning(warning.type) },
            description = warning.description,
        )
    }
}

@Composable
private fun ConditionCheckBox(checkedState: Boolean, onCheckedChange: (Boolean) -> Unit, description: TextReference) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = { onCheckedChange.invoke(!checkedState) })
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        IconToggleButton(
            checked = checkedState,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(ResetCardScreenTestTags.CHECKBOX),
        ) {
            AnimatedContent(targetState = checkedState, label = "Update checked state") { checked ->
                Icon(
                    painter = painterResource(
                        if (checked) {
                            CoreUiR.drawable.ic_accepted_20
                        } else {
                            CoreUiR.drawable.ic_unticked_20
                        },
                    ),
                    contentDescription = null,
                    tint = if (checked) {
                        TangemTheme.colors.control.checked
                    } else {
                        TangemTheme.colors3.icon.secondary
                    },
                )
            }
        }

        Text(
            text = description.resolveReference(),
            style = TangemTheme.typography.body2,
            color = TangemTheme.colors3.text.secondary,
            modifier = Modifier.testTag(ResetCardScreenTestTags.CHECKBOX_TEXT),
        )
    }
}

/**
 * It's helps to create an adaptive layout.
 * ResetButton will be attach to the bottom of large screen or will be inside scroll layout of small screen.
 *
 * @param scrollState flag determines if screen is small (has scroll) or large (hasn't scroll)
 */
@Composable
private fun ColumnScope.DynamicSpacer(scrollState: ScrollState) {
    if (!scrollState.canScrollBackward && !scrollState.canScrollForward) {
        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ResetButton(enabled: Boolean, onResetButtonClick: () -> Unit) {
    DetailsMainButton(
        title = stringResourceSafe(id = R.string.reset_card_to_factory_button_title),
        onClick = onResetButtonClick,
        enabled = enabled,
    )
}

@Composable
private fun CommonResetDialog(dialog: ResetCardDialog) {
    BasicDialog(
        title = stringResourceSafe(dialog.titleResId),
        message = stringResourceSafe(dialog.messageResId),
        dismissButton = DialogButtonUM(
            title = stringResourceSafe(id = R.string.common_cancel),
            onClick = dialog.onDismiss,
        ),
        confirmButton = DialogButtonUM(
            title = stringResourceSafe(id = R.string.card_settings_action_sheet_reset),
            isWarning = true,
            onClick = dialog.onConfirmClick,
        ),
        onDismissDialog = dialog.onDismiss,
    )
}

@Composable
private fun CompletedResetDialog(dialog: ResetCardDialog) {
    BasicDialog(
        title = stringResourceSafe(id = dialog.titleResId),
        message = stringResourceSafe(id = dialog.messageResId),
        confirmButton = DialogButtonUM(
            title = stringResourceSafe(id = R.string.common_ok),
            onClick = dialog.onConfirmClick,
        ),
        onDismissDialog = {},
        isDismissable = false,
    )
}

// region Preview
@Composable
private fun ResetCardScreenSample(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(TangemTheme.colors3.bg.primary),
    ) {
        ResetCardScreen(
            state = ResetCardUM(
                isResetButtonEnabled = true,
                warningsToShow = persistentListOf(
                    ResetCardUM.WarningUM(
                        isChecked = false,
                        type = ResetCardUM.WarningType.LOST_WALLET_ACCESS,
                        description = TextReference.Res(id = R.string.reset_card_to_factory_condition_1),
                    ),
                ),
                descriptionText = TextReference.Res(R.string.reset_card_with_backup_to_factory_message),
                onResetButtonClick = {},
                onToggleWarning = {},
                dialog = null,
            ),
            onBackClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ResetCardScreenPreview() {
    TangemThemePreview {
        ResetCardScreenSample()
    }
}
// endregion Preview