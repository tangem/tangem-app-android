package com.tangem.feature.referral.mainbutton.model

import com.tangem.core.ui.extensions.TextReference

internal sealed interface ReferralMainButtonUM {

    data object Hidden : ReferralMainButtonUM

    /** @property animationText text the button expands into once; `null` when there is nothing to show */
    data class Shown(
        val animationText: TextReference?,
        val onClick: () -> Unit,
        val onAnimationStarted: () -> Unit,
    ) : ReferralMainButtonUM
}