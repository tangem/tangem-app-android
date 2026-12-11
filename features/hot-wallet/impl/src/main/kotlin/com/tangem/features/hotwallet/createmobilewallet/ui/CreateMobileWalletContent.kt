package com.tangem.features.hotwallet.createmobilewallet.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.PrimaryButton
import com.tangem.core.ui.components.SecondaryButton
import com.tangem.core.ui.components.appbar.TangemTopAppBar
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.components.feature.FeatureBlock
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.appendColored
import com.tangem.core.ui.extensions.appendWithStyledPlaceholder
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.features.hotwallet.createmobilewallet.entity.CreateMobileWalletUM
import com.tangem.core.ui.R as CoreUiR

@Suppress("LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateMobileWalletContent(state: CreateMobileWalletUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(TangemTheme.colors3.bg.primary)
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        TangemTopAppBar(
            modifier = Modifier
                .statusBarsPadding(),
            startButton = TopAppBarButtonUM.Back(state.onBackClick),
            title = TextReference.EMPTY,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp,
                    top = 24.dp,
                    end = 16.dp,
                ),
        ) {
            Icon(
                modifier = Modifier
                    .fillMaxWidth(),
                painter = painterResource(CoreUiR.drawable.ic_create_mobile_wallet_56),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.secondary,
            )
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        top = 20.dp,
                        end = 16.dp,
                    ),
                text = stringResourceSafe(R.string.hw_create_title),
                style = TangemTheme.typography.h2,
                color = TangemTheme.colors3.text.primary,
                textAlign = TextAlign.Center,
            )
            FeatureBlock(
                modifier = Modifier
                    .padding(top = 32.dp),
                title = stringResourceSafe(R.string.hw_create_keys_title),
                description = stringResourceSafe(R.string.hw_create_keys_description),
                iconRes = CoreUiR.drawable.ic_protect_24,
            )
            FeatureBlock(
                modifier = Modifier
                    .padding(top = 24.dp),
                title = stringResourceSafe(R.string.hw_create_seed_title),
                description = stringResourceSafe(R.string.hw_create_seed_description),
                iconRes = CoreUiR.drawable.ic_seed_phrase_24,
            )
            FeatureBlock(
                modifier = Modifier
                    .padding(top = 24.dp),
                title = stringResourceSafe(R.string.hw_create_upgrade_title),
                description = stringResourceSafe(R.string.hw_create_upgrade_description),
                iconRes = CoreUiR.drawable.ic_tangem_card_24,
            )
        }
        val termsTemplate = stringResourceSafe(R.string.onboarding_create_wallet_term_of_conditions_text)
        val termsLinkText = stringResourceSafe(R.string.disclaimer_title)
        val termsLinkColor = TangemTheme.colors3.text.accent.blue
        Text(
            text = buildAnnotatedString {
                appendWithStyledPlaceholder(template = termsTemplate) {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "tos_link",
                            styles = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.None)),
                        ) { state.onTermsClick() },
                    ) {
                        appendColored(text = termsLinkText, color = termsLinkColor)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    top = 16.dp,
                    end = 16.dp,
                ),
            style = TangemTheme.typography.caption2,
            color = TangemTheme.colors3.text.secondary,
            textAlign = TextAlign.Center,
        )
        SecondaryButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    top = 16.dp,
                    end = 16.dp,
                ),
            text = stringResourceSafe(R.string.hw_import_existing_wallet),
            onClick = state.onImportClick,
        )
        PrimaryButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 16.dp,
                ),
            text = stringResourceSafe(R.string.onboarding_create_wallet_button_create_wallet),
            showProgress = state.isCreateButtonLoading,
            onClick = state.onCreateClick,
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewCreateWalletContent() {
    TangemThemePreview {
        CreateMobileWalletContent(
            state = CreateMobileWalletUM(
                onBackClick = {},
                isCreateButtonLoading = false,
                onImportClick = {},
                onCreateClick = {},
                onTermsClick = {},
            ),
        )
    }
}