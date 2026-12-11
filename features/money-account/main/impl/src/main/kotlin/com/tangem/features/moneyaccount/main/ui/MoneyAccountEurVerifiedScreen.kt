package com.tangem.features.moneyaccount.main.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.datasource.CollectionPreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonGroup
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.ds2.statusscreen.TangemStatusScreen
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_24
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountEurVerifiedUM

@Composable
internal fun MoneyAccountEurVerifiedScreen(
    state: MoneyAccountEurVerifiedUM,
    animated: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        TangemStatusScreen(
            variant = TangemStatusScreen.Variant.Success,
            title = resourceReference(R.string.tangempay_verified_title),
            description = resourceReference(R.string.money_account_eur_verified_description),
            animated = animated,
            asset = {
                TangemStatusIcon(
                    kind = TangemStatusIcon.Kind.Checkmark,
                    modifier = Modifier.size(40.dp),
                    animated = animated,
                )
            },
            footer = {
                TangemButtonGroup(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    TangemButton(
                        variant = TangemButton.Variant.Primary,
                        size = TangemButton.Size.X12,
                        isLoading = state.isActivationInProgress,
                        text = resourceReference(R.string.common_activate),
                        iconEnd = state.activateIconEnd,
                        onClick = state.onActivateClick,
                    )
                }
            },
        )
        TangemTopNavigation(
            modifier = Modifier.align(Alignment.TopCenter),
            endButton = { TangemButton.Close(onClick = state.onCloseClick) },
        )
    }
}

@Preview(showBackground = true, widthDp = 402, heightDp = 874)
@Preview(showBackground = true, widthDp = 402, heightDp = 874, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MoneyAccountEurVerifiedScreenPreview(
    @PreviewParameter(MoneyAccountEurVerifiedPreviewProvider::class) state: MoneyAccountEurVerifiedUM,
) {
    TangemThemePreviewRedesign {
        MoneyAccountEurVerifiedScreen(state = state, animated = false)
    }
}

private class MoneyAccountEurVerifiedPreviewProvider : CollectionPreviewParameterProvider<MoneyAccountEurVerifiedUM>(
    collection = listOf(
        MoneyAccountEurVerifiedUM(
            activateIconEnd = TangemIconUM.Icon(imageVector = Icons.ic_logo_tangem_24),
            isActivationInProgress = false,
            onActivateClick = {},
            onCloseClick = {},
        ),
        MoneyAccountEurVerifiedUM(
            activateIconEnd = null,
            isActivationInProgress = true,
            onActivateClick = {},
            onCloseClick = {},
        ),
    ),
)