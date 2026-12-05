package com.tangem.features.callprotection.impl.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonGroup
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_warning_28
import com.tangem.features.callprotection.impl.ui.state.CallProtectionUM

@Composable
internal fun CallProtectionWarningModal(state: CallProtectionUM) {
    HideKeyboardWhenShown(isShown = state.isWarningShown)

    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = state.isWarningShown,
            content = TangemBottomSheetConfigContent.Empty,
            onDismissRequest = state.onWarningDismiss,
        ),
        onBack = state.onWarningDismiss,
        scrollableContent = false,
        title = {
            TangemModal.TopNavigation(
                endButton = { TangemButton.Close(onClick = state.onWarningDismiss) },
            )
        },
    ) {
        Column(modifier = Modifier.weight(weight = 1f, fill = false)) {
            TangemModalStatus(
                modifier = Modifier
                    .weight(weight = 1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                variant = TangemModalStatus.Variant.Error,
                title = resourceReference(R.string.phone_call_protection_warning_title),
                description = resourceReference(R.string.phone_call_protection_warning_description),
                asset = {
                    TangemModalStatus.Avatar(
                        variant = TangemModalStatus.Variant.Error,
                        imageVector = Icons.ic_warning_28,
                    )
                },
            )
            WarningFooter(state = state)
        }
    }
}

/**
 * The modal makes room for the keyboard only when a field inside it is focused, so a keyboard left open by the
 * screen under the banner (amount, address) would cover the warning and its buttons.
 */
@Composable
private fun HideKeyboardWhenShown(isShown: Boolean) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(isShown) {
        if (isShown) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
}

@Composable
private fun WarningFooter(state: CallProtectionUM) {
    TangemFooter(
        modifier = Modifier.fillMaxWidth(),
        windowInsets = TangemFooter.ModalWindowInsets,
        fadeVariant = TangemFade.Variant.Hard,
        fadeEnabled = false,
    ) {
        TangemButtonGroup(modifier = Modifier.fillMaxWidth()) {
            if (state.isContactSupportAvailable) {
                TangemButton(
                    variant = TangemButton.Variant.Secondary,
                    size = TangemButton.Size.X12,
                    text = resourceReference(R.string.common_contact_support),
                    onClick = state.onContactSupportClick,
                )
            }
            TangemButton(
                variant = TangemButton.Variant.Primary,
                size = TangemButton.Size.X12,
                text = resourceReference(R.string.common_got_it),
                onClick = state.onGotItClick,
            )
        }
    }
}

@Preview(widthDp = 360, heightDp = 640)
@Preview(widthDp = 360, heightDp = 640, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CallProtectionWarningModalPreview() {
    TangemThemePreviewRedesign {
        CallProtectionWarningModal(
            state = CallProtectionUM(
                isBannerVisible = true,
                isWarningShown = true,
                isContactSupportAvailable = true,
                onBannerClick = {},
                onWarningDismiss = {},
                onGotItClick = {},
                onContactSupportClick = {},
            ),
        )
    }
}