package com.tangem.feature.wallet.presentation.common.preview

import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.ds.row.internal.TangemRowTailUM
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.event.consumedEvent
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.feature.wallet.impl.R
import com.tangem.feature.wallet.presentation.common.WalletPreviewDataLegacy.topBarConfig
import com.tangem.feature.wallet.presentation.preview.WalletBalancePreview
import com.tangem.feature.wallet.presentation.preview.WalletPreviewData
import com.tangem.feature.wallet.presentation.wallet.state.model.*
import com.tangem.features.polymarket.api.walletblock.PolymarketWalletBlockUM
import com.tangem.features.tangempay.entity.TangemPayMainUM
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import kotlinx.collections.immutable.persistentListOf

internal object WalletScreenPreviewData {

    private val tokenRowDefault = TangemTokenRowUM.Content(
        id = "1",
        headIconUM = TangemIconUM.Currency(CurrencyIconState.Loading),
        titleUM = TangemTokenRowUM.TitleUM.Content(
            text = stringReference("Bitcoin"),
        ),
        subtitleUM = TangemTokenRowUM.SubtitleUM.Content(
            text = stringReference("Bitcoin"),
        ),
        topEndContentUM = TangemTokenRowUM.EndContentUM.Content(
            text = stringReference("1 234,56 \$"),
        ),
        bottomEndContentUM = TangemTokenRowUM.EndContentUM.Content(
            text = stringReference("0,12345678 BTC"),
        ),
        promoBannerUM = TangemTokenRowUM.PromoBannerUM.Empty,
        tailUM = TangemRowTailUM.Empty,
        onItemClick = {},
        onItemLongClick = { _, _ -> },
    )

    private val accountRowDefault = TangemTokenRowUM.Content(
        id = "1",
        headIconUM = TangemIconUM.Currency(CurrencyIconState.Loading),
        titleUM = TangemTokenRowUM.TitleUM.Content(
            text = stringReference("Main Account"),
        ),
        subtitleUM = TangemTokenRowUM.SubtitleUM.Content(
            text = stringReference("2 tokens"),
        ),
        topEndContentUM = TangemTokenRowUM.EndContentUM.Content(
            text = stringReference("1 234,56 \$"),
        ),
        bottomEndContentUM = TangemTokenRowUM.EndContentUM.Content(
            text = stringReference("0,12345678 BTC"),
        ),
        promoBannerUM = TangemTokenRowUM.PromoBannerUM.Empty,
        tailUM = TangemRowTailUM.Empty,
        onItemClick = {},
        onItemLongClick = { _, _ -> },
    )

    private val tokenListDefault = WalletTokensListUM.Content(
        tokenList = persistentListOf(
            TokensListItemUM2.Token(tokenRowDefault.copy(id = "0")),
            TokensListItemUM2.Token(tokenRowDefault.copy(id = "1")),
            TokensListItemUM2.Token(tokenRowDefault.copy(id = "2")),
        ),
        organizeButtonUM = TangemButtonUM(
            text = resourceReference(R.string.organize_tokens_title),
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X9,
            iconStart = TangemIconUM.Icon(iconRes = R.drawable.ic_filter_default_24),
            onClick = {},
        ),
    )

    private val tokenListAccounts = WalletTokensListUM.Content(
        tokenList = persistentListOf(
            TokensListItemUM2.Portfolio(
                tokenRowUM = accountRowDefault.copy(id = "0"),
                tokenList = persistentListOf(
                    TokensListItemUM2.Token(tokenRowDefault.copy(id = "1")),
                    TokensListItemUM2.Token(tokenRowDefault.copy(id = "2")),
                ),
                isExpanded = true,
                isCollapsable = true,
                onEmptyClick = {},
            ),
            TokensListItemUM2.Portfolio(
                tokenRowUM = accountRowDefault.copy(id = "3"),
                tokenList = persistentListOf(
                    TokensListItemUM2.Token(tokenRowDefault.copy(id = "4")),
                    TokensListItemUM2.Token(tokenRowDefault.copy(id = "5")),
                ),
                isExpanded = true,
                isCollapsable = true,
                onEmptyClick = {},
            ),
        ),
        organizeButtonUM = TangemButtonUM(
            text = resourceReference(R.string.organize_tokens_title),
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X9,
            iconStart = TangemIconUM.Icon(iconRes = R.drawable.ic_filter_default_24),
            onClick = {},
        ),
    )

    private val tokenListAccountsWithEmpty = WalletTokensListUM.Content(
        tokenList = persistentListOf(
            TokensListItemUM2.Portfolio(
                tokenRowUM = accountRowDefault.copy(id = "0"),
                tokenList = persistentListOf(),
                isExpanded = true,
                isCollapsable = true,
                onEmptyClick = {},
            ),
            TokensListItemUM2.Portfolio(
                tokenRowUM = accountRowDefault.copy(id = "3"),
                tokenList = persistentListOf(),
                isExpanded = false,
                isCollapsable = true,
                onEmptyClick = {},
            ),
        ),
        organizeButtonUM = TangemButtonUM(
            text = resourceReference(R.string.organize_tokens_title),
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X9,
            iconStart = TangemIconUM.Icon(iconRes = R.drawable.ic_filter_default_24),
            onClick = {},
        ),
    )

    private val walletLocked = WalletUM.Locked(
        walletsBalanceUM = WalletBalancePreview.empty,
        buttons = WalletPreviewData.disabledActionButtons,
        type = WalletType.Cold,
        notifications = persistentListOf(
            WalletNotificationUM.UnlockWallets({}),
        ),
    )

    private val walletDefault = WalletUM.Content(
        walletsBalanceUM = WalletBalancePreview.content,
        buttons = WalletPreviewData.actionButtons,
        type = WalletType.Cold,
        isMultiCurrency = true,
        pullToRefreshConfig = PullToRefreshConfig(
            isRefreshing = false,
            onRefresh = {},
        ),
        notifications = persistentListOf(),
        notificationsCarousel = persistentListOf(),
        tokensListUM = tokenListDefault,
        nftState = WalletNFTItemUM.Content(
            previews = persistentListOf(),
            collectionsCount = 0,
            allAssetsCount = 0,
            noCollectionAssetsCount = 0,
            isFlickering = false,
            onItemClick = {},
        ),
        tangemPayMainUM = TangemPayMainUM.Loading,
        moneyAccountMainUM = MoneyAccountMainUM.Empty,
        polymarketWalletBlockUM = PolymarketWalletBlockUM.Hidden,
    )

    private val walletEmpty = WalletUM.Content(
        walletsBalanceUM = WalletBalancePreview.empty,
        buttons = WalletPreviewData.disabledActionButtons,
        type = WalletType.Cold,
        isMultiCurrency = true,
        pullToRefreshConfig = PullToRefreshConfig(
            isRefreshing = false,
            onRefresh = {},
        ),
        notifications = persistentListOf(),
        notificationsCarousel = persistentListOf(),
        tokensListUM = WalletTokensListUM.Empty(onEmptyClick = {}),
        nftState = WalletNFTItemUM.Hidden,
        tangemPayMainUM = TangemPayMainUM.Empty,
        moneyAccountMainUM = MoneyAccountMainUM.Empty,
        polymarketWalletBlockUM = PolymarketWalletBlockUM.Hidden,
    )

    private val walletAccountDefault = walletDefault.copy(
        tokensListUM = tokenListAccounts,
    )

    private val walletAccountEmpty = walletEmpty.copy(
        walletsBalanceUM = WalletBalancePreview.content,
        tokensListUM = tokenListAccountsWithEmpty,
    )

    val defaultState = WalletScreenState(
        topBarConfig = topBarConfig,
        selectedWalletIndex = 0,
        wallets = persistentListOf(),
        wallets2 = persistentListOf(
            walletDefault,
            walletEmpty,
            walletLocked,
            walletAccountDefault,
            walletAccountEmpty,
        ),
        onWalletChange = { _, _ -> },
        event = consumedEvent(),
        isHidingMode = false,
        shouldShowMarketsOnboarding = false,
        onDismissMarketsTooltip = {},
    )

    val defaultAccountState = defaultState.copy(
        selectedWalletIndex = 3,
    )

    val emptyState = defaultState.copy(
        selectedWalletIndex = 1,
    )

    val emptyAccountState = defaultState.copy(
        selectedWalletIndex = 4,
    )

    val lockedState = defaultState.copy(
        selectedWalletIndex = 2,
    )
}