@file:RemoveWithToggle(
    toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
    description = "Rename over the old file",
)

package com.tangem.features.managetokens.ui

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import com.tangem.common.ui.tokens.toTokenIconState
import com.tangem.core.res.R
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.components.fields.entity.SearchBarUM
import com.tangem.core.ui.components.list.InfiniteListHandler
import com.tangem.core.ui.components.rows.ArrowRow
import com.tangem.core.ui.decorations.roundedShapeItemDecoration
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.row.*
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.toggle.TangemSwitch
import com.tangem.core.ui.ds2.tokenicon.TangemTokenIcon
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.event.EventEffect
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.res.LocalHapticManager
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_chevron_down_20
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_20
import com.tangem.core.ui.res.generated.icons.ic_sign_plus_20
import com.tangem.core.ui.test.ManageTokensScreenTestTags
import com.tangem.core.ui.utils.rememberHideKeyboardNestedScrollConnection
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.features.managetokens.entity.NetworkLabel
import com.tangem.features.managetokens.entity.NetworkLabelUM
import com.tangem.features.managetokens.entity.item.CurrencyItemUM
import com.tangem.features.managetokens.entity.item.CurrencyItemUM.Basic.NetworksUM
import com.tangem.features.managetokens.entity.item.CurrencyNetworkUM
import com.tangem.features.managetokens.entity.managetokens.ManageTokensTopBarUM
import com.tangem.features.managetokens.entity.managetokens.ManageTokensUM
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.ui.R as CoreUiR

private const val ADD_CUSTOM_TOKEN_KEY = "add_custom_token"
private const val NEXT_BATCH_LOADER_KEY = "next_batch_loader"
private const val CHEVRON_ROTATION_EXPANDED = 180f
private const val CHEVRON_ROTATION_COLLAPSED = 0f

@Composable
internal fun ManageTokensScreenDs(state: ManageTokensUM, modifier: Modifier = Modifier) {
    var footerHeightPx by remember { mutableIntStateOf(0) }
    val footerHeight = with(LocalDensity.current) { footerHeightPx.toDp() }

    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = { Header(state = state) },
        overlay = {
            Footer(
                state = state,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.ime)
                    .onSizeChanged { size -> footerHeightPx = size.height },
            )
        },
    ) { contentPadding ->
        Content(
            state = state,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = maxOf(footerHeight, contentPadding.calculateBottomPadding()) + 8.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
internal fun Header(state: ManageTokensUM) {
    Column {
        state.topBar?.let { topBar ->
            TangemTopNavigation(
                title = topBar.title,
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                onClose = topBar.onBackButtonClick,
            )
        }
        TangemSearch(
            state = state.searchState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun Content(state: ManageTokensUM, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val addCustomTokenButton = (state.topBar as? ManageTokensTopBarUM.ManageContent)?.endButton

    LazyColumn(
        modifier = modifier.nestedScroll(rememberHideKeyboardNestedScrollConnection()),
        state = listState,
        contentPadding = contentPadding,
    ) {
        if (addCustomTokenButton != null) {
            item(key = ADD_CUSTOM_TOKEN_KEY) {
                AddCustomTokenItem(
                    button = addCustomTokenButton,
                    modifier = Modifier
                        .padding(top = 16.dp, start = 16.dp, end = 16.dp, bottom = 8.dp)
                        .roundedShapeItemDecoration(
                            currentIndex = 0,
                            lastIndex = 0,
                            backgroundColor = TangemTheme.colors3.bg.secondary,
                            radius = 24.dp,
                            addDefaultPadding = false,
                        ),
                )
            }
        }

        currencyItems(items = state.items, isEditable = state is ManageTokensUM.ManageContent)

        if (state.isNextBatchLoading) {
            item(key = NEXT_BATCH_LOADER_KEY) {
                TangemLoader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                        .wrapContentWidth(),
                )
            }
        }
    }

    InfiniteListHandler(
        listState = listState,
        buffer = LOAD_ITEMS_BUFFER,
        onLoadMore = state.loadMore,
    )

    EventEffect(event = state.scrollToTop) {
        listState.animateScrollToItem(index = 0)
    }
}

internal fun LazyListScope.currencyItems(items: ImmutableList<CurrencyItemUM>, isEditable: Boolean) {
    itemsIndexed(items = items, key = { _, item -> item.id.value }) { index, item ->
        val cardModifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .roundedShapeItemDecoration(
                currentIndex = index,
                lastIndex = items.lastIndex,
                backgroundColor = TangemTheme.colors3.bg.secondary,
                addDefaultPadding = false,
                radius = 24.dp,
            )

        when (item) {
            is CurrencyItemUM.Basic -> BasicCurrencyItem(item = item, isEditable = isEditable, modifier = cardModifier)
            is CurrencyItemUM.Custom -> CustomCurrencyItem(item = item, modifier = cardModifier)
            is CurrencyItemUM.Loading -> LoadingCurrencyItem(modifier = cardModifier)
            is CurrencyItemUM.SearchNothingFound -> SearchNothingFound(modifier = Modifier.fillParentMaxSize())
        }
    }
}

@Composable
private fun AddCustomTokenItem(button: TopAppBarButtonUM, modifier: Modifier = Modifier) {
    TangemRow(
        modifier = modifier,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = {
            TangemAvatar(
                state = TangemAvatar.UiState.Icon(
                    imageVector = Icons.ic_sign_plus_20,
                    appearance = TangemAvatar.Appearance.Info,
                ),
                size = TangemAvatar.Size.X40,
            )
        },
        titleSlot = {
            TangemRowText(text = resourceReference(R.string.add_custom_token_title), role = TangemRowTextRole.Title)
        },
        onClick = button.onClicked,
    )
}

@Composable
private fun BasicCurrencyItem(item: CurrencyItemUM.Basic, isEditable: Boolean, modifier: Modifier = Modifier) {
    val isExpanded = item.networks is NetworksUM.Expanded
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) CHEVRON_ROTATION_EXPANDED else CHEVRON_ROTATION_COLLAPSED,
        label = "chevron_rotation",
    )

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        TangemRow(
            modifier = Modifier.testTag(ManageTokensScreenTestTags.TOKEN_ITEM),
            contentLead = TangemRowContentLead.Start,
            verticalAlignment = TangemRowVerticalAlignment.Center,
            startSlot = { CurrencyIcon(icon = item.icon) },
            titleSlot = { NameWithSymbol(name = item.name, symbol = item.symbol) },
            endSlot = {
                Icon(
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation),
                    imageVector = Icons.ic_chevron_down_20,
                    tint = TangemTheme.colors3.icon.tertiary,
                    contentDescription = null,
                )
            },
            onClick = item.onExpandClick,
        )

        NetworksList(networks = item.networks, currencyId = item.id.value, isEditable = isEditable)
    }
}

@Composable
private fun NetworksList(networks: NetworksUM, currencyId: String, isEditable: Boolean) {
    AnimatedVisibility(
        visible = networks is NetworksUM.Expanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        label = "networks_visibility",
    ) {
        val items = (networks as? NetworksUM.Expanded)?.networks

        // Keeps the rows while collapsing, so the exit animation has content to shrink
        val rememberedItems = remember(key1 = currencyId) { items }
        val currentItems = items ?: rememberedItems

        Column(modifier = Modifier.padding(start = 16.dp)) {
            currentItems?.fastForEachIndexed { index, network ->
                ArrowRow(isLastItem = index == currentItems.lastIndex) {
                    NetworkItem(network = network, isEditable = isEditable)
                }
            }
        }
    }
}

@Composable
private fun NetworkItem(network: CurrencyNetworkUM, isEditable: Boolean) {
    val hapticManager = LocalHapticManager.current

    TangemRow(
        modifier = Modifier
            .combinedClickable(
                onLongClick = network.onLongClick,
                onClick = {},
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            )
            .padding(start = 8.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        includeInnerPaddings = false,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = {
            Image(
                modifier = Modifier
                    .size(20.dp)
                    .testTag(ManageTokensScreenTestTags.NETWORK_ICON),
                painter = painterResource(id = network.iconResId),
                contentDescription = null,
            )
        },
        titleSlot = {
            TangemRowText(
                modifier = Modifier
                    .testTag(ManageTokensScreenTestTags.NETWORK_NAME),
                text = network.network.name,
                role = TangemRowTextRole.Title,
            )
            NetworkLabel(label = network.label, modifier = Modifier.align(Alignment.CenterVertically))
        },
        endSlot = {
            if (isEditable) {
                TangemSwitch(
                    modifier = Modifier.testTag(ManageTokensScreenTestTags.SWITCH),
                    checked = network.isSelected,
                    contentDescription = network.network.name,
                    onCheckedChange = { checked ->
                        hapticManager.perform(
                            if (checked) TangemHapticEffect.View.ToggleOn else TangemHapticEffect.View.ToggleOff,
                        )
                        network.onSelectedStateChange(checked)
                    },
                )
            }
        },
    )
}

@Composable
private fun CustomCurrencyItem(item: CurrencyItemUM.Custom, modifier: Modifier = Modifier) {
    TangemRow(
        modifier = modifier,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = { CurrencyIcon(icon = item.icon) },
        titleSlot = { NameWithSymbol(name = item.name, symbol = item.symbol) },
        endSlot = {
            TangemButton(
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X8,
                text = resourceReference(R.string.manage_tokens_remove),
                onClick = item.onRemoveClick,
            )
        },
    )
}

@Composable
internal fun LoadingCurrencyItem(modifier: Modifier = Modifier) {
    TangemRow(
        modifier = modifier,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = { TangemShimmer(modifier = Modifier.size(40.dp), radius = 20.dp) },
        titleSlot = {
            TangemShimmer(style = TangemTheme.typography3.body.medium, modifier = Modifier.width(70.dp))
        },
    )
}

@Composable
internal fun SearchNothingFound(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = stringResourceSafe(R.string.markets_search_token_no_result_title),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.tertiary,
        )
    }
}

@Composable
internal fun CurrencyIcon(icon: CurrencyIconState) {
    TangemTokenIcon(state = icon.toTokenIconState(), size = TangemTokenIcon.Size.X40)
}

@Composable
internal fun RowScope.NameWithSymbol(name: String, symbol: String) {
    TangemRowText(
        modifier = Modifier
            .weight(weight = 1f, fill = false)
            .alignByBaseline(),
        text = name,
        role = TangemRowTextRole.Title,
    )
    Spacer(modifier = Modifier.width(4.dp))
    Text(
        modifier = Modifier.alignByBaseline(),
        text = symbol,
        style = TangemTheme.typography3.caption.medium,
        color = TangemTheme.colors3.text.secondary,
        maxLines = 1,
    )
}

@Composable
private fun Footer(state: ManageTokensUM, modifier: Modifier = Modifier) {
    if (state !is ManageTokensUM.ManageContent) return

    AnimatedVisibility(visible = state.hasChanges, modifier = modifier, label = "save_button_visibility") {
        TangemFooter {
            TangemButton(
                modifier = Modifier.fillMaxWidth(),
                text = resourceReference(R.string.common_save),
                isLoading = state.isSavingInProgress,
                isEnabled = !state.isSavingInProgress,
                iconEnd = TangemIconUM.Icon(Icons.ic_logo_tangem_20).takeIf { state.shouldInteractWithColdWallet },
                onClick = state.saveChanges,
                size = TangemButton.Size.X12,
            )
        }
    }
}

// region Preview
@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Preview(showBackground = true, widthDp = 360, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_ManageTokensScreenDs() {
    TangemThemePreviewRedesign {
        ManageTokensScreenDs(state = previewState())
    }
}

private fun previewState() = ManageTokensUM.ManageContent(
    popBack = {},
    isInitialBatchLoading = false,
    isNextBatchLoading = false,
    items = previewManageTokensItems(),
    topBar = ManageTokensTopBarUM.ManageContent(
        title = resourceReference(R.string.main_manage_tokens),
        onBackButtonClick = {},
        endButton = TopAppBarButtonUM.Icon(iconRes = CoreUiR.drawable.ic_plus_24, onClicked = {}),
    ),
    search = previewSearchBar(),
    loadMore = { false },
    saveChanges = {},
    hasChanges = true,
    isSavingInProgress = false,
    shouldInteractWithColdWallet = true,
)

internal fun previewSearchBar() = SearchBarUM(
    placeholderText = resourceReference(R.string.common_search),
    query = "",
    onQueryChange = {},
    isActive = false,
    onActiveChange = {},
)

internal fun previewManageTokensItems() = persistentListOf(
    previewCurrency(id = "bitcoin", name = "Bitcoin", symbol = "BTC", networks = NetworksUM.Collapsed),
    previewCurrency(
        id = "tether",
        name = "Tether",
        symbol = "USDT",
        networks = NetworksUM.Expanded(
            persistentListOf(
                previewNetwork(
                    id = "solana",
                    name = "Solana",
                    label = previewBadge(R.string.manage_tokens_network_featured_tag, TangemBadge.Status.Warning),
                ),
                previewNetwork(
                    id = "tron",
                    name = "Tron",
                    label = previewBadge(R.string.manage_tokens_network_popular_tag, TangemBadge.Status.Violet),
                ),
                previewNetwork(
                    id = "ethereum",
                    name = "Ethereum",
                    isMainNetwork = true,
                    label = previewBadge(R.string.manage_tokens_network_main_tag, TangemBadge.Status.Info),
                ),
                previewNetwork(
                    id = "arbitrum",
                    name = "Arbitrum",
                    isMainNetwork = true,
                    label = previewBadge(R.string.manage_tokens_network_main_l2_tag, TangemBadge.Status.Info),
                ),
                previewNetwork(id = "polygon", name = "Polygon", label = NetworkLabelUM.Text("ERC20")),
                previewNetwork(id = "ton", name = "Ton", isSelected = false),
            ),
        ),
    ),
    previewCurrency(id = "bnb", name = "BNB", symbol = "BNB", networks = NetworksUM.Collapsed),
)

private fun previewCurrency(id: String, name: String, symbol: String, networks: NetworksUM) = CurrencyItemUM.Basic(
    id = ManagedCryptoCurrency.ID(id),
    name = name,
    symbol = symbol,
    icon = CurrencyIconState.CoinIcon(
        url = null,
        fallbackResId = CoreUiR.drawable.img_btc_22,
        isGrayscale = false,
        shouldShowCustomBadge = false,
    ),
    networks = networks,
    onExpandClick = {},
)

private fun previewBadge(@StringRes textRes: Int, status: TangemBadge.Status) = NetworkLabelUM.Badge(
    TangemBadgeUM(text = resourceReference(textRes), status = status, size = TangemBadge.Size.X4),
)

private fun previewNetwork(
    id: String,
    name: String,
    isMainNetwork: Boolean = false,
    label: NetworkLabelUM? = null,
    isSelected: Boolean = true,
): CurrencyNetworkUM {
    val derivationPath = Network.DerivationPath.None
    return CurrencyNetworkUM(
        network = Network(
            id = Network.ID(value = id, derivationPath = derivationPath),
            name = name,
            currencySymbol = id.uppercase(),
            derivationPath = derivationPath,
            isTestnet = false,
            standardType = Network.StandardType.Unspecified(name = ""),
            hasFiatFeeRate = false,
            canHandleTokens = true,
            transactionExtrasType = Network.TransactionExtrasType.NONE,
            nameResolvingType = Network.NameResolvingType.NONE,
        ),
        name = name.uppercase(),
        type = "",
        currencySymbol = id.uppercase(),
        iconResId = CoreUiR.drawable.img_eth_22,
        isMainNetwork = isMainNetwork,
        label = label,
        isSelected = isSelected,
        onSelectedStateChange = {},
        onLongClick = {},
    )
}
// endregion