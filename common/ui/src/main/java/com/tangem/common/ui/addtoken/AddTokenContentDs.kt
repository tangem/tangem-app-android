@file:RemoveWithToggle(
    toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
    description = "Rename over the old file",
)

package com.tangem.common.ui.addtoken

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.account.PortfolioSelectRowV2
import com.tangem.core.res.R
import com.tangem.core.ui.components.SpacerH
import com.tangem.core.ui.components.token.state.TokenItemState
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.tokenicon.TangemTokenIcon
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_24
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.core.ui.R as CoreUiR

/**
 * Design-system v3 variant of [AddTokenContentV2]: the confirm step of adding a token — the token,
 * the portfolio (when there is a choice), the network, and the Confirm button.
 */
@Composable
fun AddTokenContentDs(state: AddTokenUM, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        TokenHeader(state = state)

        val cardColor = TangemTheme.colors3.bg.transparent.onMaterial.primary
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.portfolio.isMultiChoice) {
                PortfolioSelectRowV2(
                    state = state.portfolio,
                    modifier = Modifier
                        .clip(shape = RoundedCornerShape(20.dp))
                        .background(color = cardColor),
                )
            }
            NetworkRow(state = state.network, backgroundColor = cardColor)
        }

        SpacerH(16.dp)

        ConfirmButton(state = state.button, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun TokenHeader(state: AddTokenUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TangemTokenIcon(state = state.tokenIcon, size = TangemTokenIcon.Size.X72)

        SpacerH(16.dp)

        when (val title = state.tokenToAdd.titleState) {
            is TokenItemState.TitleState.Content -> Text(
                text = title.text.resolveReference(),
                style = TangemTheme.typography3.heading.medium,
                color = TangemTheme.colors3.text.primary,
                textAlign = TextAlign.Center,
            )
            TokenItemState.TitleState.Loading -> TangemShimmer(
                style = TangemTheme.typography3.heading.medium,
                modifier = Modifier.width(96.dp),
            )
            TokenItemState.TitleState.Locked -> Box(modifier = Modifier.size(width = 96.dp, height = 32.dp))
        }

        val symbol = state.tokenSymbol
        if (symbol != null) {
            SpacerH(2.dp)
            Text(
                text = symbol.resolveReference(),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.secondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun NetworkRow(state: AddTokenUM.Network, backgroundColor: Color) {
    TangemRow(
        modifier = Modifier
            .clip(shape = RoundedCornerShape(20.dp))
            .background(color = backgroundColor),
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = {
            Image(
                modifier = Modifier.size(40.dp),
                painter = painterResource(id = state.icon),
                contentDescription = null,
            )
        },
        titleSlot = {
            TangemRowText(text = resourceReference(R.string.wc_common_network), role = TangemRowTextRole.Subtitle)
        },
        subtitleSlot = { TangemRowText(text = state.name, role = TangemRowTextRole.Title) },
        endSlot = {
            if (state.isEditable) {
                Icon(
                    modifier = Modifier.size(20.dp),
                    painter = painterResource(id = CoreUiR.drawable.ic_select_choice_20),
                    contentDescription = null,
                    tint = TangemTheme.colors3.icon.secondary,
                )
            }
        },
        onClick = state.onClick.takeIf { state.isEditable },
    )
}

@Composable
private fun ConfirmButton(state: AddTokenUM.Button, modifier: Modifier = Modifier) {
    TangemButton(
        modifier = modifier,
        size = TangemButton.Size.X12,
        isEnabled = state.isEnabled,
        isLoading = state.shouldShowProgress,
        iconEnd = TangemIconUM.Icon(Icons.ic_logo_tangem_24).takeIf {
            state.isEnabled && state.isTangemIconVisible
        },
        text = state.text,
        onClick = state.onConfirmClick,
    )
}

// region Preview
@Preview(widthDp = 360, showBackground = true)
@Preview(widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_AddTokenContentDs(@PreviewParameter(AddTokenPreviewProvider::class) state: AddTokenUM) {
    TangemThemePreviewRedesign {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary)
                .padding(horizontal = 16.dp),
        ) {
            AddTokenContentDs(state = state)
        }
    }
}
// endregion