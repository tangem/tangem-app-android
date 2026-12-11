package com.tangem.features.pushnotifications.impl.presentation.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.common.ui.onboarding.OnboardingShowcase
import com.tangem.common.ui.onboarding.OnboardingShowcaseHeroIcon
import com.tangem.common.ui.onboarding.OnboardingShowcaseItem
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_bell_20
import com.tangem.core.ui.res.generated.icons.ic_star_20
import com.tangem.core.ui.utils.requestPermission
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun OnboardingPushNotificationsScreen(
    onAllowClick: () -> Unit,
    onAllowPermission: () -> Unit,
    onDenyPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val requestPushPermission = requestPermission(
        onAllow = onAllowPermission,
        onDeny = onDenyPermission,
        permission = PUSH_PERMISSION,
    )

    OnboardingShowcase(
        title = resourceReference(R.string.user_push_notification_agreement_header),
        items = persistentListOf(
            OnboardingShowcaseItem(
                icon = Icons.ic_bell_20,
                title = resourceReference(R.string.user_push_notification_agreement_argument_one_title),
                subTitle = resourceReference(R.string.user_push_notification_agreement_argument_one_subtitle),
            ),
            OnboardingShowcaseItem(
                icon = Icons.ic_star_20,
                title = resourceReference(R.string.user_push_notification_agreement_argument_two_title_v2),
                subTitle = resourceReference(R.string.user_push_notification_agreement_argument_two_subtitle_v2),
            ),
        ),
        button = TangemButtonUM(
            text = resourceReference(R.string.common_allow),
            size = TangemButton.Size.X12,
            onClick = {
                onAllowClick()
                requestPushPermission()
            },
        ),
        modifier = modifier.navigationBarsPadding(),
        hero = {
            OnboardingShowcaseHeroIcon(
                iconRes = CoreUiR.drawable.ic_notification_56,
                tint = TangemTheme.colors3.icon.tertiary,
            )
        },
    )
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_OnboardingPushNotificationsScreen() {
    TangemThemePreviewRedesign {
        OnboardingPushNotificationsScreen(
            onAllowClick = {},
            onAllowPermission = {},
            onDenyPermission = {},
        )
    }
}