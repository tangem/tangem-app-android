@file:RemoveWithToggle(
    toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
    description = "Rename over the old file",
)

package com.tangem.features.commonfeatures.impl.addtoportfolio.ui

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.tangem.core.res.R
import com.tangem.core.ui.components.rows.model.BlockchainRowUM
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.ds2.checkbox.TangemCheckmark
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.ChooseNetworkBottomSheetTestTags
import com.tangem.features.commonfeatures.impl.addtoportfolio.ui.state.ChooseNetworkUM
import com.tangem.features.commonfeatures.impl.addtoportfolio.ui.state.ChooseNetworkUM.NetworkRowUM
import com.tangem.features.managetokens.entity.NetworkLabel
import com.tangem.features.managetokens.entity.NetworkLabelUM
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun ChooseNetworkContentDs(state: ChooseNetworkUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = TangemTheme.colors3.bg.transparent.onMaterial.primary,
                shape = RoundedCornerShape(24.dp),
            ),
    ) {
        state.rows.fastForEach { row ->
            key(row.network.id) {
                NetworkRow(row = row, onClick = { state.onNetworkClick(row.network) })
            }
        }
    }
}

@Composable
private fun NetworkRow(row: NetworkRowUM, onClick: () -> Unit) {
    val network = row.network
    TangemRow(
        modifier = Modifier.testTag(ChooseNetworkBottomSheetTestTags.NETWORK_ITEM),
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = {
            Image(
                modifier = Modifier.size(40.dp),
                painter = painterResource(id = network.iconResId),
                contentDescription = null,
            )
        },
        titleSlot = {
            Text(
                modifier = Modifier.weight(weight = 1f, fill = false),
                text = network.name,
                style = TangemTheme.typography3.body.medium,
                color = if (network.isEnabled) TangemTheme.colors3.text.primary else TangemTheme.colors3.text.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(4.dp))
            NetworkLabel(label = row.label, modifier = Modifier.align(Alignment.CenterVertically))
        },
        endSlot = {
            when {
                !network.isEnabled -> {
                    TangemBadge(text = resourceReference(R.string.common_added), size = TangemBadge.Size.X6)
                }
                row.isChecked -> TangemCheckmark(checked = true, onCheckedChange = { onClick() })
            }
        },
        onClick = onClick.takeIf { network.isEnabled },
    )
}

// region Preview
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_ChooseNetworkContentDs_Picked() {
    ChooseNetworkPreview(selectedNetworkId = "tron")
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_ChooseNetworkContentDs_NothingPicked() {
    ChooseNetworkPreview(selectedNetworkId = null)
}

@Composable
private fun ChooseNetworkPreview(selectedNetworkId: String?) {
    TangemThemePreviewRedesign {
        ChooseNetworkContentDs(
            state = ChooseNetworkUM(
                networks = persistentListOf(),
                onNetworkClick = {},
                rows = listOf(
                    previewRow(
                        id = "binance-smart-chain",
                        name = "BNB Smart Chain",
                        label = previewBadge(R.string.manage_tokens_network_featured_tag, TangemBadge.Status.Warning),
                    ),
                    previewRow(
                        id = "tron",
                        name = "Tron",
                        label = previewBadge(R.string.manage_tokens_network_popular_tag, TangemBadge.Status.Violet),
                    ),
                    previewRow(
                        id = "ethereum",
                        name = "Ethereum",
                        label = previewBadge(R.string.manage_tokens_network_main_tag, TangemBadge.Status.Info),
                    ),
                    previewRow(
                        id = "arbitrum-one",
                        name = "Arbitrum",
                        label = previewBadge(R.string.manage_tokens_network_main_l2_tag, TangemBadge.Status.Info),
                    ),
                    previewRow(id = "polygon", name = "Polygon", label = NetworkLabelUM.Text("ERC20")),
                    previewRow(
                        id = "avalanche",
                        name = "Avalanche",
                        label = NetworkLabelUM.Text("ERC20"),
                        isEnabled = false,
                    ),
                ).map { row -> row.copy(isChecked = row.network.id == selectedNetworkId) }.toPersistentList(),
            ),
        )
    }
}

private fun previewBadge(@StringRes textRes: Int, status: TangemBadge.Status) = NetworkLabelUM.Badge(
    TangemBadgeUM(text = resourceReference(textRes), status = status, size = TangemBadge.Size.X4),
)

private fun previewRow(id: String, name: String, label: NetworkLabelUM?, isEnabled: Boolean = true) = NetworkRowUM(
    network = BlockchainRowUM(
        id = id,
        name = name,
        type = "",
        iconResId = CoreUiR.drawable.img_eth_22,
        isMainNetwork = false,
        isSelected = true,
        isEnabled = isEnabled,
    ),
    label = label,
    isChecked = false,
)
// endregion