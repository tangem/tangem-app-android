package com.tangem.features.survey.impl.nativesurvey.invite.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent

@Immutable
internal data class NativeSurveyInviteUM(
    val isLoading: Boolean,
    val onShown: () -> Unit,
    val onCloseClick: () -> Unit,
    val onBack: () -> Unit,
    val onDismissRequest: () -> Unit,
    val onShareClick: () -> Unit,
) : TangemBottomSheetConfigContent