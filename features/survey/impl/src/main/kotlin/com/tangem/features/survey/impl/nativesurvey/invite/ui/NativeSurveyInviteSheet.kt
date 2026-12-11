package com.tangem.features.survey.impl.nativesurvey.invite.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.message.modal.MessageModalContent
import com.tangem.core.ui.message.modal.messageModalUM
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_star_28_filled
import com.tangem.features.survey.impl.nativesurvey.invite.ui.state.NativeSurveyInviteUM

/**
 * [Figma](https://www.figma.com/design/Qqm0dNTOnqtxLYEcmgc32C/Store?node-id=30565-154181)
 *
 * Not a MessageModal: it reports the cross, back and swipe as one dismissal, and the analytics tells them apart.
 */
@Composable
internal fun NativeSurveyInviteSheet(state: NativeSurveyInviteUM) {
    TangemModal<NativeSurveyInviteUM>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = state.onDismissRequest,
            content = state,
        ),
        onBack = state.onBack,
        scrollableContent = false,
        title = { content ->
            TangemModal.TopNavigation(
                endButton = {
                    val closeLabel = stringResourceSafe(R.string.common_close)
                    TangemButton.Close(
                        modifier = Modifier.semantics { contentDescription = closeLabel },
                        onClick = content.onCloseClick,
                    )
                },
            )
        },
        content = { content ->
            Content(state = content, modifier = Modifier.weight(weight = 1f, fill = false))
        },
    )
}

@Composable
private fun Content(state: NativeSurveyInviteUM, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { state.onShown() }

    val message = remember(state.isLoading, state.onShareClick) {
        messageModalUM {
            status {
                variant = TangemModalStatus.Variant.Info
                title = resourceReference(R.string.native_survey_invite_title)
                description = resourceReference(R.string.native_survey_invite_description)
                glyph(Icons.ic_star_28_filled)
            }
            primaryButton {
                text = resourceReference(R.string.native_survey_share_feedback)
                isLoading = state.isLoading
                onClick { state.onShareClick() }
            }
        }
    }
    MessageModalContent(state = message, modifier = modifier)
}

// region Preview
@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Preview(showBackground = true, widthDp = 360, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(showBackground = true, widthDp = 320, heightDp = 800, fontScale = 2f)
@Composable
private fun NativeSurveyInviteSheetPreview() {
    TangemThemePreviewRedesign(alwaysShowBottomSheets = true) {
        NativeSurveyInviteSheet(
            state = NativeSurveyInviteUM(
                isLoading = false,
                onShown = {},
                onCloseClick = {},
                onBack = {},
                onDismissRequest = {},
                onShareClick = {},
            ),
        )
    }
}
// endregion