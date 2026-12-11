package com.tangem.features.biometry.impl.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.common.ui.onboarding.OnboardingShowcase
import com.tangem.common.ui.onboarding.OnboardingShowcaseHeroIcon
import com.tangem.common.ui.onboarding.OnboardingShowcaseItem
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_lock_20
import com.tangem.core.ui.res.generated.icons.ic_scan_face_20
import com.tangem.features.biometry.impl.ui.state.AskBiometryUM
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun OnboardingAskBiometry(state: AskBiometryUM, modifier: Modifier = Modifier) {
    OnboardingShowcase(
        title = resourceReference(R.string.save_user_wallet_agreement_header_biometrics),
        items = persistentListOf(
            OnboardingShowcaseItem(
                icon = Icons.ic_scan_face_20,
                title = resourceReference(R.string.save_user_wallet_agreement_access_title),
                subTitle = resourceReference(R.string.save_user_wallet_agreement_access_description),
            ),
            OnboardingShowcaseItem(
                icon = Icons.ic_lock_20,
                title = resourceReference(R.string.save_user_wallet_agreement_code_title),
                subTitle = resourceReference(R.string.save_user_wallet_agreement_code_description_biometrics),
            ),
        ),
        button = TangemButtonUM(
            text = resourceReference(R.string.common_allow),
            size = TangemButton.Size.X12,
            isLoading = state.shouldShowProgress,
            onClick = state.onAllowClick,
        ),
        modifier = modifier,
        hero = {
            OnboardingShowcaseHeroIcon(
                iconRes = CoreUiR.drawable.ic_fingerprint_24,
                tint = TangemTheme.colors3.icon.secondary,
            )
        },
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Preview(showBackground = true, widthDp = 360, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_OnboardingAskBiometry() {
    TangemThemePreviewRedesign {
        OnboardingAskBiometry(
            state = AskBiometryUM(),
            modifier = Modifier.background(TangemTheme.colors3.bg.primary),
        )
    }
}