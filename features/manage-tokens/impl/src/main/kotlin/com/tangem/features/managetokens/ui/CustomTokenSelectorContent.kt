package com.tangem.features.managetokens.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.block.information.InformationBlock
import com.tangem.core.ui.components.bottomFade
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.components.rows.ChainRow
import com.tangem.core.ui.components.rows.model.ChainRowUM
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.AddCustomTokenScreenTestTags
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.managetokens.component.AddCustomTokenMode
import com.tangem.features.managetokens.component.CustomTokenSelectorComponent
import com.tangem.features.managetokens.component.preview.PreviewCustomTokenSelectorComponent
import com.tangem.features.managetokens.entity.customtoken.CustomTokenSelectorUM
import com.tangem.features.managetokens.entity.customtoken.SelectedDerivationPath
import com.tangem.features.managetokens.entity.customtoken.SelectedNetwork
import com.tangem.features.managetokens.entity.item.CurrencyNetworkUM
import com.tangem.features.managetokens.entity.item.DerivationPathUM
import com.tangem.features.managetokens.ui.component.AddCustomTokenDescription
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun CustomTokenSelectorContent(model: CustomTokenSelectorUM, modifier: Modifier = Modifier) {
    val bottomBarHeight = with(LocalDensity.current) { WindowInsets.systemBars.getBottom(this).toDp() }
    val lastIndex = model.items.lastIndex

    LazyColumn(
        modifier = modifier
            .testTag(AddCustomTokenScreenTestTags.SELECTOR_LIST)
            .background(color = TangemTheme.colors3.bg.primary)
            .bottomFade(),
        contentPadding = PaddingValues(
            bottom = 96.dp + bottomBarHeight,
        ),
    ) {
        item {
            Header(model.header)
        }

        itemsIndexed(
            items = model.items,
            key = { _, item -> item.id },
        ) { index, item ->
            val itemModifier = Modifier
                .fillMaxWidth()
                .clip(
                    shape = when {
                        model.header !is CustomTokenSelectorUM.HeaderUM.Description && index == 0 -> {
                            RoundedCornerShape(
                                topStart = 16.dp,
                                topEnd = 16.dp,
                            )
                        }
                        index == lastIndex -> {
                            RoundedCornerShape(
                                bottomStart = 16.dp,
                                bottomEnd = 16.dp,
                            )
                        }
                        else -> {
                            RectangleShape
                        }
                    },
                )
                .background(color = TangemTheme.colors3.bg.secondary)
                .clickable(onClick = { item.onSelectedStateChange(true) })
                .padding(horizontal = 4.dp)

            when (item) {
                is CurrencyNetworkUM -> {
                    NetworkItem(
                        modifier = itemModifier.testTag(AddCustomTokenScreenTestTags.networkRow(item.name)),
                        model = item,
                    )
                }
                is DerivationPathUM -> {
                    DerivationPathItem(
                        modifier = itemModifier.testTag(AddCustomTokenScreenTestTags.derivationRow(item.id)),
                        model = item,
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(header: CustomTokenSelectorUM.HeaderUM, modifier: Modifier = Modifier) {
    when (header) {
        is CustomTokenSelectorUM.HeaderUM.CustomDerivationButton -> {
            CustomDerivationButton(
                modifier = modifier
                    .padding(vertical = 16.dp)
                    .testTag(AddCustomTokenScreenTestTags.CUSTOM_DERIVATION_BUTTON),
                enteredDerivationPath = header.value,
                isSelected = header.value != null,
                onClick = header.onClick,
            )
        }
        is CustomTokenSelectorUM.HeaderUM.Description -> {
            Column(
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AddCustomTokenDescription()
                Box(
                    modifier = modifier
                        .fillMaxWidth()
                        .heightIn(min = 36.dp)
                        .background(
                            color = TangemTheme.colors3.bg.secondary,
                            shape = TangemTheme.shapes.bottomSheet,
                        ),
                ) {
                    Text(
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .padding(horizontal = 12.dp),
                        text = stringResourceSafe(R.string.add_custom_token_choose_network),
                        style = TangemTheme.typography.subtitle2,
                        color = TangemTheme.colors3.text.secondary,
                    )
                }
            }
        }
        is CustomTokenSelectorUM.HeaderUM.None -> {
            Spacer(modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun NetworkItem(model: CurrencyNetworkUM, modifier: Modifier = Modifier) {
    ChainRow(
        modifier = modifier,
        model = with(model) {
            ChainRowUM(
                name = name,
                type = currencySymbol,
                icon = CurrencyIconState.CoinIcon(
                    url = null,
                    fallbackResId = model.iconResId,
                    isGrayscale = false,
                    shouldShowCustomBadge = false,
                ),
                shouldShowCustom = false,
            )
        },
        action = {
            SelectedIcon(isVisible = model.isSelected)
        },
    )
}

@Composable
private fun CustomDerivationButton(
    enteredDerivationPath: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    InformationBlock(
        modifier = modifier
            .clip(TangemTheme.shapes.roundedCornersXMedium)
            .clickable(onClick = onClick),
        title = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResourceSafe(id = R.string.custom_token_custom_derivation),
                    style = TangemTheme.typography.caption2,
                    color = TangemTheme.colors3.text.secondary,
                )
                Text(
                    modifier = Modifier.padding(bottom = 12.dp),
                    text = enteredDerivationPath
                        ?: stringResourceSafe(id = R.string.custom_token_custom_derivation_title),
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.primary,
                )
            }
        },
        action = {
            SelectedIcon(isVisible = isSelected)
        },
    )
}

@Composable
private fun DerivationPathItem(model: DerivationPathUM, modifier: Modifier = Modifier) {
    InformationBlock(
        modifier = modifier,
        shape = RectangleShape,
        title = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = model.networkName.resolveReference(),
                    style = TangemTheme.typography.caption2,
                    color = TangemTheme.colors3.text.secondary,
                )

                Text(
                    modifier = Modifier.padding(bottom = 12.dp),
                    text = model.value,
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.primary,
                )
            }
        },
        action = {
            SelectedIcon(isVisible = model.isSelected)
        },
    )
}

@Composable
private fun SelectedIcon(isVisible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        modifier = modifier.size(24.dp),
        visible = isVisible,
    ) {
        Icon(
            painter = painterResource(id = CoreUiR.drawable.ic_check_24),
            tint = TangemTheme.colors3.icon.accent.blue,
            contentDescription = null,
        )
    }
}

// region Preview
@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun Preview_CustomTokenNetworkSelectorContent(
    @PreviewParameter(CustomTokenNetworkSelectorComponentPreviewProvider::class)
    component: CustomTokenSelectorComponent,
) {
    TangemThemePreview {
        component.Content(modifier = Modifier)
    }
}

private class CustomTokenNetworkSelectorComponentPreviewProvider :
    PreviewParameterProvider<CustomTokenSelectorComponent> {

    private val derivationPath = Network.DerivationPath.Card("m/44'/0'/0'/0/0")
    private val mode: AddCustomTokenMode get() = AddCustomTokenMode(UserWalletId(stringValue = "321"))

    override val values: Sequence<CustomTokenSelectorComponent>
        get() = sequenceOf(
            PreviewCustomTokenSelectorComponent(
                params = CustomTokenSelectorComponent.Params.DerivationPathSelector(
                    mode = mode,
                    selectedNetwork = SelectedNetwork(
                        id = Network.ID(value = "0", derivationPath = derivationPath),
                        name = "Ethereum",
                        derivationPath = derivationPath,
                        canHandleTokens = true,
                    ),
                    selectedDerivationPath = SelectedDerivationPath(
                        id = Network.ID(value = "0", derivationPath = derivationPath),
                        value = derivationPath,
                        name = "",
                        isDefault = false,
                    ),
                    onDerivationPathSelected = { _, _ -> },
                ),
            ),
            PreviewCustomTokenSelectorComponent(
                params = CustomTokenSelectorComponent.Params.NetworkSelector(
                    mode = mode,
                    selectedNetwork = SelectedNetwork(
                        id = Network.ID(value = "0", derivationPath = derivationPath),
                        name = "Ethereum",
                        derivationPath = derivationPath,
                        canHandleTokens = true,
                    ),
                    onNetworkSelected = {},
                ),
            ),
        )
}
// endregion Preview