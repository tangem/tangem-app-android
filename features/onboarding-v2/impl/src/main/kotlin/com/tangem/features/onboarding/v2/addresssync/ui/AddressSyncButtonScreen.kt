package com.tangem.features.onboarding.v2.addresssync.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.common.ui.onboarding.OnboardingShowcase
import com.tangem.common.ui.onboarding.OnboardingShowcaseItem
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_28
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_20
import com.tangem.core.ui.res.generated.icons.ic_success_20
import com.tangem.core.ui.res.generated.icons.ic_wallet_checkmark_20
import com.tangem.features.onboarding.v2.addresssync.model.AddressSyncState
import com.tangem.features.onboarding.v2.impl.R
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun AddressSyncButtonScreen(
    state: AddressSyncState.Success,
    onSyncClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OnboardingShowcase(
        title = resourceReference(R.string.onboarding_sync_wallet_title),
        items = persistentListOf(
            OnboardingShowcaseItem(
                icon = Icons.ic_success_20,
                title = resourceReference(R.string.onboarding_sync_wallet_assets_title),
                subTitle = resourceReference(R.string.onboarding_sync_wallet_assets_description),
            ),
            OnboardingShowcaseItem(
                icon = Icons.ic_wallet_checkmark_20,
                title = resourceReference(R.string.onboarding_sync_wallet_authorization_title),
                subTitle = resourceReference(R.string.onboarding_sync_wallet_authorization_description),
            ),
        ),
        button = TangemButtonUM(
            text = resourceReference(R.string.onboarding_sync_wallet_button),
            size = TangemButton.Size.X12,
            iconEnd = TangemIconUM.Icon(imageVector = Icons.ic_logo_tangem_20),
            isLoading = state.isButtonLoading,
            onClick = onSyncClick,
        ),
        modifier = modifier,
        hero = {
            TangemAvatar(
                state = TangemAvatar.UiState.Icon(
                    imageVector = Icons.ic_arrow_refresh_28,
                    appearance = TangemAvatar.Appearance.Info,
                ),
                size = TangemAvatar.Size.X72,
            )
        },
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Preview(showBackground = true, widthDp = 360, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AddressSyncButtonScreenPreview() {
    TangemThemePreviewRedesign {
        AddressSyncButtonScreen(
            state = AddressSyncState.Success(currencies = emptyList()),
            onSyncClick = {},
            modifier = Modifier.background(TangemTheme.colors3.bg.primary),
        )
    }
}