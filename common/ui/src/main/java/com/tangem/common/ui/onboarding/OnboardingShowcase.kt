@file:Suppress("MagicNumber")

package com.tangem.common.ui.onboarding

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_lock_20
import com.tangem.core.ui.res.generated.icons.ic_scan_face_20
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.ui.R as CoreUiR

@Composable
fun OnboardingShowcase(
    title: TextReference,
    items: ImmutableList<OnboardingShowcaseItem>,
    button: TangemButtonUM,
    modifier: Modifier = Modifier,
    hero: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 32.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                hero()
                Text(
                    text = title.resolveReference(),
                    style = TangemTheme.typography3.heading.medium,
                    color = TangemTheme.colors3.text.primary,
                    textAlign = TextAlign.Center,
                )
            }
            Items(items = items)
        }
        TangemButton(
            buttonUM = button,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

data class OnboardingShowcaseItem(
    val icon: ImageVector,
    val title: TextReference,
    val subTitle: TextReference,
)

@Composable
fun OnboardingShowcaseHeroIcon(@DrawableRes iconRes: Int, tint: Color, modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(id = iconRes),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(72.dp),
    )
}

@Composable
private fun Items(items: ImmutableList<OnboardingShowcaseItem>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        items.forEach { item -> Item(item) }
    }
}

@Composable
private fun Item(item: OnboardingShowcaseItem) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(color = TangemTheme.colors3.bg.transparent.secondary, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = TangemTheme.colors3.icon.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.title.resolveReference(),
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.primary,
            )
            Text(
                text = item.subTitle.resolveReference(),
                style = TangemTheme.typography3.subheading.medium,
                color = TangemTheme.colors3.text.secondary,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Preview(showBackground = true, widthDp = 360, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OnboardingShowcasePreview() {
    TangemThemePreviewRedesign {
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
                onClick = {},
            ),
            modifier = Modifier.background(TangemTheme.colors3.bg.primary),
            hero = {
                OnboardingShowcaseHeroIcon(
                    iconRes = CoreUiR.drawable.ic_fingerprint_24,
                    tint = TangemTheme.colors3.icon.secondary,
                )
            },
        )
    }
}