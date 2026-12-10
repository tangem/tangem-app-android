package com.tangem.feature.tester.presentation.actions

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ShareCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.tangem.core.ui.components.AdditionalTextInputDialogUM
import com.tangem.core.ui.components.DialogButtonUM
import com.tangem.core.ui.components.PrimaryButton
import com.tangem.core.ui.components.SelectorDialog
import com.tangem.core.ui.components.TextInputDialog
import com.tangem.core.ui.components.appbar.AppBarWithBackButton
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.utils.findActivity
import com.tangem.feature.tester.impl.R
import com.tangem.feature.tester.presentation.actions.TesterActionsContentState.HideAllCurrenciesUM
import com.tangem.feature.tester.presentation.actions.TesterActionsContentState.UsedeskTokenTtlUM
import com.tangem.utils.logging.TangemLogger
import kotlinx.collections.immutable.toImmutableList
import java.io.File
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import com.tangem.core.res.R as CoreResR

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TesterActionsScreen(state: TesterActionsContentState, modifier: Modifier = Modifier) {
    var shouldShowTtlSelector by remember { mutableStateOf(value = false) }
    var shouldShowTtlCustomInput by remember { mutableStateOf(value = false) }
    var shouldShowUpgradeBannerBalanceInput by remember { mutableStateOf(value = false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(TangemTheme.colors3.bg.primary),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        stickyHeader {
            AppBarWithBackButton(
                text = stringResourceSafe(R.string.tester_actions),
                onBackClick = state.onBackClick,
            )
        }

        item {
            val onClick = remember(state.hideAllCurrenciesUM) {
                { (state.hideAllCurrenciesUM as? HideAllCurrenciesUM.Clickable)?.onClick?.invoke() ?: Unit }
            }
            TesterActionItem(
                name = stringResourceSafe(R.string.hide_all_currencies),
                progress = state.hideAllCurrenciesUM is HideAllCurrenciesUM.Progress,
                onClick = onClick,
            )
        }

        item {
            TesterActionItem(
                name = stringResourceSafe(id = R.string.usedesk_token_ttl, state.usedeskTokenTtlUM.currentLabel),
                onClick = { shouldShowTtlSelector = true },
            )
        }

        item {
            val activity = LocalContext.current.findActivity()

            TesterActionItem(
                name = stringResourceSafe(id = R.string.share_logs),
                onClick = { activity.shareFile(file = state.shareLogsUM.file) },
                enabled = state.shareLogsUM.file != null,
            )
        }

        upgradeBannerThresholdItems(
            um = state.upgradeBannerThresholdUM,
            onCheckClick = { shouldShowUpgradeBannerBalanceInput = true },
        )

        adOfferToolsItem(um = state.adOfferToolsUM)
    }

    if (shouldShowUpgradeBannerBalanceInput) {
        UpgradeBannerBalanceInputDialog(
            um = state.upgradeBannerThresholdUM,
            onDismiss = { shouldShowUpgradeBannerBalanceInput = false },
        )
    }

    if (shouldShowTtlSelector) {
        UsedeskTtlSelectorDialog(
            um = state.usedeskTokenTtlUM,
            onCustomRequest = {
                shouldShowTtlSelector = false
                shouldShowTtlCustomInput = true
            },
            onDismiss = { shouldShowTtlSelector = false },
        )
    }

    if (shouldShowTtlCustomInput) {
        UsedeskTtlCustomInputDialog(
            um = state.usedeskTokenTtlUM,
            onDismiss = { shouldShowTtlCustomInput = false },
        )
    }
}

@Composable
private fun TesterActionItem(name: String, onClick: () -> Unit, progress: Boolean = false, enabled: Boolean = true) {
    PrimaryButton(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth(),
        text = name,
        onClick = onClick,
        showProgress = progress,
        enabled = enabled,
    )
}

@Composable
private fun UsedeskTtlSelectorDialog(um: UsedeskTokenTtlUM, onCustomRequest: () -> Unit, onDismiss: () -> Unit) {
    val customLabel = stringResourceSafe(R.string.usedesk_token_ttl_custom)
    val items = remember(um.presets, customLabel) {
        (um.presets.map(UsedeskTokenTtlUM.Preset::label) + customLabel).toImmutableList()
    }
    val selectedIndex = remember(um.presets, um.currentLabel) {
        um.presets.indexOfFirst { it.label == um.currentLabel }
            .takeIf { it >= 0 }
            ?: um.presets.size
    }

    SelectorDialog(
        title = stringResourceSafe(R.string.usedesk_token_ttl_title),
        items = items,
        selectedItemIndex = selectedIndex,
        confirmButton = DialogButtonUM(
            title = stringResourceSafe(id = CoreResR.string.common_close),
            onClick = onDismiss,
        ),
        onSelect = { index ->
            val preset = um.presets.getOrNull(index)
            if (preset != null) {
                um.onPresetSelected(preset.millis)
                onDismiss()
            } else {
                onCustomRequest()
            }
        },
        onDismissDialog = onDismiss,
    )
}

@Composable
private fun UsedeskTtlCustomInputDialog(um: UsedeskTokenTtlUM, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue()) }
    val minutes = value.text.toLongOrNull()
    val isValid = minutes != null && minutes > 0

    TextInputDialog(
        title = stringResourceSafe(R.string.usedesk_token_ttl_title),
        fieldValue = value,
        onValueChange = { newValue -> value = newValue.copy(text = newValue.text.filter(Char::isDigit)) },
        textFieldParams = AdditionalTextInputDialogUM(
            label = stringResourceSafe(R.string.usedesk_token_ttl_custom),
            placeholder = "15",
        ),
        confirmButton = DialogButtonUM(
            isEnabled = isValid,
            onClick = {
                if (isValid) um.onCustomMinutesSelected(minutes)
                onDismiss()
            },
        ),
        dismissButton = DialogButtonUM(
            title = stringResourceSafe(id = CoreResR.string.common_close),
            onClick = onDismiss,
        ),
        onDismissDialog = onDismiss,
    )
}

private fun LazyListScope.upgradeBannerThresholdItems(
    um: TesterActionsContentState.UpgradeBannerThresholdUM,
    onCheckClick: () -> Unit,
) {
    item {
        TesterActionItem(
            name = stringResourceSafe(id = R.string.upgrade_banner_check_threshold),
            onClick = onCheckClick,
        )
    }

    item {
        TesterActionItem(
            name = stringResourceSafe(id = R.string.upgrade_banner_reset_threshold),
            onClick = um.onResetClick,
        )
    }
}

@Composable
private fun UpgradeBannerBalanceInputDialog(
    um: TesterActionsContentState.UpgradeBannerThresholdUM,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue()) }
    val usdBalance = value.text.replace(',', '.').toBigDecimalOrNull()

    TextInputDialog(
        title = stringResourceSafe(R.string.upgrade_banner_check_threshold),
        fieldValue = value,
        onValueChange = { newValue ->
            value = newValue.copy(text = newValue.text.filter { it.isDigit() || it == '.' || it == ',' })
        },
        textFieldParams = AdditionalTextInputDialogUM(
            label = stringResourceSafe(R.string.upgrade_banner_check_threshold_hint),
            placeholder = "100",
        ),
        confirmButton = DialogButtonUM(
            isEnabled = usdBalance != null,
            onClick = {
                if (usdBalance != null) um.onCheckUsdBalance(usdBalance)
                onDismiss()
            },
        ),
        dismissButton = DialogButtonUM(
            title = stringResourceSafe(id = CoreResR.string.common_close),
            onClick = onDismiss,
        ),
        onDismissDialog = onDismiss,
    )
}

private fun Activity.shareFile(file: File?) {
    val originalIntent = createEmailShareIntent(activity = this, file = file)

    try {
        val chooserIntent = Intent.createChooser(originalIntent, "Share logs...")

        ContextCompat.startActivity(this, chooserIntent, null)
    } catch (ex: Exception) {
        TangemLogger.e("Failed to share file: $ex")
    }
}

private fun createEmailShareIntent(activity: Activity, file: File?): Intent {
    val builder = ShareCompat.IntentBuilder(activity)
        .setType("text/plain")

    file?.let { existingFile ->
        builder.setStream(
            FileProvider.getUriForFile(activity, "${activity.packageName}.provider", existingFile),
        )
    }

    return builder.intent
}

// region Preview
@Composable
private fun TesterActionsScreenSample(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(TangemTheme.colors3.bg.primary),
    ) {
        TesterActionsScreen(
            state = TesterActionsContentState(
                hideAllCurrenciesUM = HideAllCurrenciesUM.Clickable {},
                usedeskTokenTtlUM = UsedeskTokenTtlUM(
                    currentLabel = "7 days",
                    presets = listOf(
                        UsedeskTokenTtlUM.Preset(label = "7 days", millis = 7.days.inWholeMilliseconds),
                        UsedeskTokenTtlUM.Preset(label = "15 minutes", millis = 15.minutes.inWholeMilliseconds),
                    ).toImmutableList(),
                    onPresetSelected = {},
                    onCustomMinutesSelected = {},
                ),
                shareLogsUM = TesterActionsContentState.ShareLogsUM(file = null),
                upgradeBannerThresholdUM = TesterActionsContentState.UpgradeBannerThresholdUM(
                    onCheckUsdBalance = {},
                    onResetClick = {},
                ),
                adOfferToolsUM = TesterActionsContentState.AdOfferToolsUM(
                    storedKey = "offer_tron_swap",
                    onSendClick = { _, _, _, _, _ -> },
                    onClearKeyClick = {},
                    onRestartClick = {},
                ),
                onBackClick = {},
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TesterActionsScreenPreview() {
    TangemThemePreview {
        TesterActionsScreenSample()
    }
}
// endregion Preview