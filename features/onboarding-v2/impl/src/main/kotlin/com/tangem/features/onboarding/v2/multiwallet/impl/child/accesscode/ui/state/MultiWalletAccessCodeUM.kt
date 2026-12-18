package com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.ui.state

import androidx.compose.ui.text.input.TextFieldValue

internal data class MultiWalletAccessCodeUM(
    val step: Step = Step.Intro,
    val accessCodeFirst: TextFieldValue = TextFieldValue(""),
    val accessCodeSecond: TextFieldValue = TextFieldValue(""),
    val hasCodesNotMatchError: Boolean = false,
    val hasAtLeast4CharError: Boolean = false,
    val hasEdgeSpacesWarning: Boolean = false,
    val isPasteAllowed: Boolean = true,
    val onAccessCodeFirstChange: (TextFieldValue) -> Unit = {},
    val onAccessCodeSecondChange: (TextFieldValue) -> Unit = {},
    val onContinue: () -> Unit = {},
) {
    enum class Step {
        Intro,
        AccessCode,
        ConfirmAccessCode,
    }
}