package com.tangem.features.callprotection.impl.ui.state

import androidx.compose.runtime.Immutable

@Immutable
internal data class CallProtectionUM(
    val isBannerVisible: Boolean,
    val isWarningShown: Boolean,
    val isContactSupportAvailable: Boolean,
    val onBannerClick: () -> Unit,
    val onWarningDismiss: () -> Unit,
    val onGotItClick: () -> Unit,
    val onContactSupportClick: () -> Unit,
)