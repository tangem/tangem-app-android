package com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.OutlineTextField
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modal.modalHeightFromMeasure
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemAnimations
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_24
import com.tangem.core.ui.res.generated.icons.ic_grid_24
import com.tangem.core.ui.res.generated.icons.ic_lock_24
import com.tangem.core.ui.security.SensitiveContentEffect
import com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.ui.state.MultiWalletAccessCodeUM
import com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.ui.state.MultiWalletAccessCodeUM.Step
import kotlinx.coroutines.delay
import com.tangem.core.ui.R as CoreUiR

/** [Figma](https://www.figma.com/design/Qqm0dNTOnqtxLYEcmgc32C/Store?node-id=35807-97432) */
@Composable
internal fun MultiWalletAccessCodeModal(
    config: TangemBottomSheetConfig,
    state: MultiWalletAccessCodeUM,
    onBack: () -> Unit,
) {
    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = config,
        onBack = onBack,
        scrollableContent = false,
        title = { Header(step = state.step) },
    ) {
        SensitiveContentEffect()
        Column(
            modifier = Modifier
                .modalHeightFromMeasure(isFullHeight = true)
                .fillMaxSize(),
        ) {
            AnimatedContent(
                modifier = Modifier.weight(weight = 1f),
                targetState = state.step,
                transitionSpec = TangemAnimations.AnimatedContent
                    .slide { initial, target -> target.ordinal > initial.ordinal },
                label = "AccessCodeStep",
            ) { step ->
                when (step) {
                    Step.Intro -> IntroContent()
                    Step.AccessCode -> EnterContent(state = state, isReEnter = false)
                    Step.ConfirmAccessCode -> EnterContent(state = state, isReEnter = true)
                }
            }
            Footer(state = state)
        }
    }
}

// without buttons TopNavigation shrinks to its title, so the design's 44dp bar is enforced here
@Composable
private fun Header(step: Step) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .height(44.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (step) {
            Step.Intro -> Unit
            Step.AccessCode -> TangemModal.TopNavigation(
                title = resourceReference(R.string.onboarding_access_code_intro_title),
            )
            Step.ConfirmAccessCode -> TangemModal.TopNavigation(
                title = resourceReference(R.string.onboarding_access_code_repeat_code_title),
            )
        }
    }
}

@Composable
private fun IntroContent() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResourceSafe(R.string.onboarding_access_code_intro_title),
                style = TangemTheme.typography3.heading.medium,
                color = TangemTheme.colors3.text.primary,
                textAlign = TextAlign.Center,
            )
            Icon(
                modifier = Modifier.size(80.dp),
                imageVector = ImageVector.vectorResource(CoreUiR.drawable.ic_access_code_119),
                tint = TangemTheme.colors3.icon.secondary,
                contentDescription = null,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            FeatureRow(
                icon = Icons.ic_lock_24,
                title = stringResourceSafe(R.string.onboarding_access_code_feature_1_title),
                description = stringResourceSafe(R.string.onboarding_access_code_feature_1_description),
            )
            FeatureRow(
                icon = Icons.ic_grid_24,
                title = stringResourceSafe(R.string.onboarding_access_code_feature_2_title),
                description = stringResourceSafe(R.string.onboarding_access_code_feature_2_description),
            )
            FeatureRow(
                icon = Icons.ic_arrow_refresh_24,
                title = stringResourceSafe(R.string.onboarding_access_code_feature_3_title),
                description = stringResourceSafe(R.string.onboarding_access_code_feature_3_description),
            )
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, description: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(color = TangemTheme.colors3.bg.transparent.secondary, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                modifier = Modifier.size(24.dp),
                imageVector = icon,
                tint = TangemTheme.colors3.icon.primary,
                contentDescription = null,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.primary,
            )
            Text(
                text = description,
                style = TangemTheme.typography3.subheading.medium,
                color = TangemTheme.colors3.text.secondary,
            )
        }
    }
}

@Composable
private fun EnterContent(state: MultiWalletAccessCodeUM, isReEnter: Boolean) {
    val focusRequester = remember { FocusRequester() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Text(
            modifier = Modifier.fillMaxWidth(),
            text = if (isReEnter) {
                stringResourceSafe(R.string.onboarding_access_code_repeat_code_hint)
            } else {
                stringResourceSafe(R.string.onboarding_access_code_hint)
            },
            style = TangemTheme.typography3.body.medium,
            color = TangemTheme.colors3.text.secondary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AccessCodePasteGuard(isPasteAllowed = state.isPasteAllowed) {
                OutlineTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    isExcludedFromAutofill = true,
                    value = if (isReEnter) state.accessCodeSecond else state.accessCodeFirst,
                    onValueChange = if (isReEnter) state.onAccessCodeSecondChange else state.onAccessCodeFirstChange,
                    label = stringResourceSafe(id = R.string.onboarding_wallet_info_title_third),
                    isError = if (isReEnter) state.hasCodesNotMatchError else state.hasAtLeast4CharError,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    caption = when {
                        state.hasCodesNotMatchError && isReEnter ->
                            stringResourceSafe(R.string.onboarding_access_codes_doesnt_match)
                        state.hasAtLeast4CharError && !isReEnter ->
                            stringResourceSafe(R.string.onboarding_access_code_too_short)
                        else -> null
                    },
                )
            }
            if (state.hasEdgeSpacesWarning && !isReEnter) {
                AccessCodeEdgeSpacesWarning(modifier = Modifier.fillMaxWidth())
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(timeMillis = FOCUS_DELAY_MS)
        focusRequester.requestFocus()
    }
}

@Composable
private fun Footer(state: MultiWalletAccessCodeUM) {
    TangemFooter(
        modifier = Modifier.fillMaxWidth(),
        windowInsets = TangemFooter.ModalWindowInsets,
        fadeEnabled = false,
    ) {
        TangemButton(
            modifier = Modifier.fillMaxWidth(),
            variant = TangemButton.Variant.Primary,
            size = TangemButton.Size.X12,
            text = if (state.step == Step.ConfirmAccessCode) {
                resourceReference(R.string.common_submit)
            } else {
                resourceReference(R.string.common_continue)
            },
            onClick = state.onContinue,
        )
    }
}

private const val FOCUS_DELAY_MS = 200L

@Preview(name = "Intro", widthDp = 360, heightDp = 760)
@Preview(name = "Intro dark", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun IntroPreview() {
    MultiWalletAccessCodeModalPreview(step = Step.Intro)
}

@Preview(name = "Create", widthDp = 360, heightDp = 760)
@Preview(name = "Create dark", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CreatePreview() {
    MultiWalletAccessCodeModalPreview(step = Step.AccessCode)
}

@Preview(name = "Re-enter", widthDp = 360, heightDp = 760)
@Preview(name = "Re-enter dark", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReEnterPreview() {
    MultiWalletAccessCodeModalPreview(step = Step.ConfirmAccessCode)
}

@Composable
private fun MultiWalletAccessCodeModalPreview(step: Step) {
    TangemThemePreviewRedesign {
        MultiWalletAccessCodeModal(
            config = TangemBottomSheetConfig(
                isShown = true,
                onDismissRequest = {},
                content = TangemBottomSheetConfigContent.Empty,
            ),
            state = MultiWalletAccessCodeUM(step = step),
            onBack = {},
        )
    }
}