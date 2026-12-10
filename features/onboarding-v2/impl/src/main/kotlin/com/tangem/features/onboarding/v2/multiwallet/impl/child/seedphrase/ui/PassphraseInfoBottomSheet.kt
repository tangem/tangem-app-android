package com.tangem.features.onboarding.v2.multiwallet.impl.child.seedphrase.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.PrimaryButton
import com.tangem.core.ui.components.bottomsheets.sheet.TangemBottomSheet
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.R as CoreUiR

@Composable
fun PassphraseInfoBottomSheet(config: TangemBottomSheetConfig) {
    TangemBottomSheet(
        config = config,
        containerColor = TangemTheme.colors3.bg.primary,
    ) { _: TangemBottomSheetConfigContent.Empty ->
        PassphraseInfoBottomSheetContent(config.onDismissRequest)
    }
}

@Composable
fun PassphraseInfoBottomSheetContent(onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .background(color = TangemTheme.colors3.bg.primary)
            .fillMaxWidth(),
    ) {
        Icon(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 40.dp)
                .size(48.dp),
            painter = painterResource(id = CoreUiR.drawable.ic_information_24),
            tint = TangemTheme.colors3.icon.accent.blue,
            contentDescription = null,
        )

        Text(
            text = stringResourceSafe(id = R.string.common_passphrase),
            modifier = Modifier
                .padding(top = 40.dp)
                .align(Alignment.CenterHorizontally),
            color = TangemTheme.colors3.text.primary,
            style = TangemTheme.typography.h2,
        )

        Text(
            text = stringResourceSafe(id = R.string.onboarding_bottom_sheet_passphrase_description),
            modifier = Modifier
                .padding(top = 16.dp)
                .padding(horizontal = 24.dp)
                .align(Alignment.CenterHorizontally),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography.body2,
            textAlign = TextAlign.Center,
        )

        PrimaryButton(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(top = 40.dp)
                .padding(bottom = 32.dp)
                .fillMaxWidth(),
            text = stringResourceSafe(id = R.string.common_ok),
            onClick = onDismiss,
        )
    }
}

@Preview
@Composable
private fun PassphraseInfoBottomSheetContentPreview() {
    TangemThemePreview {
        PassphraseInfoBottomSheetContent({ })
    }
}