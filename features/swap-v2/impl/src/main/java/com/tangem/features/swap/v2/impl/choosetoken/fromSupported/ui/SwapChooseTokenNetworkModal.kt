@file:RemoveWithToggle(
    toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
    description = "Replace SwapChooseTokenNetworkBottomSheet with it",
)

package com.tangem.features.swap.v2.impl.choosetoken.fromSupported.ui

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.modal.MessageModalContent
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.ChooseNetworkBottomSheetTestTags
import com.tangem.domain.managetokens.model.NetworkRank
import com.tangem.features.managetokens.entity.NetworkLabel
import com.tangem.features.managetokens.entity.toNetworkLabelUM
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.entity.SwapChooseNetworkUM
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.entity.SwapChooseTokenNetworkContentUM
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.SwapChooseTokenFactory
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun SwapChooseTokenNetworkModal(config: TangemBottomSheetConfig) {
    TangemModal<SwapChooseTokenNetworkContentUM>(
        config = config,
        onBack = config.onDismissRequest,
        // A message scrolls its own body; an outer scroll would collapse that weighted body to zero height
        scrollableContent = config.content !is SwapChooseTokenNetworkContentUM.Message,
        title = { content ->
            if (content is SwapChooseTokenNetworkContentUM.Content) {
                TangemModal.TopNavigation(
                    title = resourceReference(R.string.common_choose_network),
                    onClose = config.onDismissRequest,
                )
            } else {
                TangemModal.TopNavigation(endButton = { TangemButton.Close(onClick = config.onDismissRequest) })
            }
        },
        content = { content ->
            when (content) {
                is SwapChooseTokenNetworkContentUM.Content -> NetworksList(networks = content.swapNetworks)
                is SwapChooseTokenNetworkContentUM.Loading -> Loading()
                is SwapChooseTokenNetworkContentUM.Message -> MessageModalContent(
                    state = content.messageModal,
                    modifier = Modifier.weight(weight = 1f, fill = false),
                    onDismissRequest = config.onDismissRequest,
                )
            }
        },
    )
}

@Composable
private fun NetworksList(networks: ImmutableList<SwapChooseNetworkUM>) {
    Column(
        modifier = Modifier
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp)
            .fillMaxWidth()
            .background(
                color = TangemTheme.colors3.bg.transparent.onMaterial.primary,
                shape = RoundedCornerShape(24.dp),
            ),
    ) {
        networks.fastForEach { network ->
            key(network.iconResId, network.title) {
                NetworkRow(network = network)
            }
        }
    }
}

@Composable
private fun NetworkRow(network: SwapChooseNetworkUM) {
    TangemRow(
        modifier = Modifier.testTag(ChooseNetworkBottomSheetTestTags.NETWORK_ITEM),
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = {
            Image(
                modifier = Modifier
                    .size(40.dp)
                    .testTag(ChooseNetworkBottomSheetTestTags.NETWORK_ICON),
                painter = painterResource(id = network.iconResId),
                contentDescription = null,
            )
        },
        titleSlot = {
            Text(
                modifier = Modifier
                    .weight(weight = 1f, fill = false)
                    .testTag(ChooseNetworkBottomSheetTestTags.NETWORK_TITLE),
                text = network.title.resolveReference(),
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(4.dp))
            NetworkLabel(
                label = network.label,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .testTag(ChooseNetworkBottomSheetTestTags.NETWORK_SUBTITLE),
            )
        },
        onClick = network.onNetworkClick,
    )
}

@Composable
private fun Loading() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
        contentAlignment = Alignment.Center,
    ) {
        TangemLoader()
    }
}

// region Preview
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_SwapChooseTokenNetworkModal(
    @PreviewParameter(SwapChooseTokenNetworkModalPreviewProvider::class) content: SwapChooseTokenNetworkContentUM,
) {
    TangemThemePreviewRedesign {
        SwapChooseTokenNetworkModal(
            config = TangemBottomSheetConfig(isShown = true, onDismissRequest = {}, content = content),
        )
    }
}

private class SwapChooseTokenNetworkModalPreviewProvider : PreviewParameterProvider<SwapChooseTokenNetworkContentUM> {
    private val errorMessage = SwapChooseTokenFactory.getErrorMessage(tokenName = "Shiba Inu", onDismiss = {})

    override val values: Sequence<SwapChooseTokenNetworkContentUM>
        get() = sequenceOf(
            SwapChooseTokenNetworkContentUM.Content(
                messageContent = errorMessage,
                swapNetworks = persistentListOf(
                    previewNetwork(name = "Ethereum", rank = NetworkRank.FEATURED, networkId = "ethereum"),
                    previewNetwork(name = "Tron", rank = NetworkRank.POPULAR, networkId = "tron"),
                    previewNetwork(name = "Ethereum", rank = NetworkRank.MAIN, networkId = "ethereum"),
                    previewNetwork(name = "Arbitrum", rank = NetworkRank.MAIN_L2, networkId = "arbitrum-one"),
                    previewNetwork(
                        name = "BNB Smart Chain",
                        rank = NetworkRank.OTHER,
                        networkId = "binance-smart-chain",
                    ),
                ),
            ),
            SwapChooseTokenNetworkContentUM.Loading(messageContent = errorMessage),
            SwapChooseTokenNetworkContentUM.Error(
                messageContent = errorMessage,
                messageModal = SwapChooseTokenFactory.getErrorModal(tokenName = "Shiba Inu", onDismiss = {}),
            ),
            SwapChooseTokenNetworkContentUM.SwapAvailable(
                messageContent = errorMessage,
                messageModal = SwapChooseTokenFactory.getSwapAvailableModal(tokenName = "Shiba Inu", onSwapClick = {}),
            ),
        )

    private fun previewNetwork(name: String, rank: NetworkRank, networkId: String) = SwapChooseNetworkUM(
        title = stringReference(name),
        subtitle = stringReference(""),
        iconResId = CoreUiR.drawable.img_eth_22,
        hasFixedRate = false,
        isMainNetwork = rank == NetworkRank.MAIN || rank == NetworkRank.MAIN_L2,
        onNetworkClick = {},
        label = rank.toNetworkLabelUM(networkId = networkId),
    )
}
// endregion