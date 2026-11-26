package com.tangem.feature.wallet.presentation.wallet.ui.components.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.notifications.notifications
import com.tangem.common.ui.notifications.notificationsCarousel
import com.tangem.core.ui.decorations.ProvideRoundedItemGroups
import com.tangem.core.ui.test.MainScreenTestTags
import com.tangem.feature.wallet.presentation.wallet.state.model.TangemPayGroupUM
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletUM
import com.tangem.feature.wallet.presentation.wallet.ui.components.multicurrency.tokensListItems2
import com.tangem.feature.wallet.presentation.wallet.ui.components.nftCollections2
import com.tangem.feature.wallet.presentation.wallet.ui.components.organizeTokens2
import com.tangem.feature.wallet.presentation.wallet.ui.components.polymarketWalletBlock
import com.tangem.feature.wallet.presentation.wallet.ui.components.tangemPay
import com.tangem.feature.wallet.presentation.wallet.ui.components.tangemPayAccountsBlock
import com.tangem.feature.wallet.presentation.wallet.ui.components.tangemPayGroup
import com.tangem.feature.wallet.presentation.wallet.ui.components.moneyAccount
import com.tangem.features.promobanners.api.PromoBannersBlockComponent
import com.tangem.features.polymarket.api.walletblock.PolymarketWalletBlockComponent
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent
import com.tangem.features.tangempay.component.TangemPayMainBlockComponent
import com.tangem.features.moneyaccount.main.component.MoneyAccountMainBlockComponent
import kotlinx.collections.immutable.toPersistentList

@Suppress("LongParameterList", "LongMethod")
@Composable
internal fun WalletListContent(
    currentWallet: WalletUM,
    isBalanceHidden: Boolean,
    isRedesignedAccountRowsEnabled: Boolean,
    listState: LazyListState,
    tangemPayComponent: TangemPayMainBlockComponent,
    moneyAccountComponent: MoneyAccountMainBlockComponent,
    tangemPayAccountsBlockComponent: TangemPayAccountsBlockComponent?,
    polymarketComponent: PolymarketWalletBlockComponent,
    contentPadding: PaddingValues,
    onOrganizeButtonBoundsChange: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
    promoBannersBlockComponent: PromoBannersBlockComponent? = null,
    walletId: String? = null,
) {
    val movableItemModifier = Modifier.padding(horizontal = 12.dp)
    val itemModifier = movableItemModifier.padding(top = 12.dp)

    ProvideRoundedItemGroups {
        LazyColumn(
            modifier = modifier.testTag(MainScreenTestTags.SCREEN_CONTAINER),
            state = listState,
            contentPadding = contentPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            overscrollEffect = rememberOverscrollEffect(),
        ) {
            notifications(
                notifications = currentWallet.notifications.map { it.messageUM }.toPersistentList(),
                modifier = movableItemModifier,
            )
            notificationsCarousel(
                modifier = movableItemModifier,
                notifications = currentWallet.notificationsCarousel.map { it.messageUM }.toPersistentList(),
            )

            jointOperationBanners(
                banners = currentWallet.jointOperationBanners,
                modifier = movableItemModifier,
            )

            promoBannersBlockComponent?.let { component ->
                item(key = "PromoBannersBlock") {
                    component.ContentWithPadding(
                        horizontalItemPadding = 12.dp,
                        modifier = Modifier.padding(top = 12.dp),
                        walletId = walletId,
                    )
                }
            }

            if (tangemPayAccountsBlockComponent != null) {
                if (currentWallet is WalletUM.Content && currentWallet.isMultiCurrency) {
                    tangemPayAccountsBlock(
                        component = tangemPayAccountsBlockComponent,
                        userWalletId = currentWallet.walletsBalanceUM.id,
                        isBalanceHidden = isBalanceHidden,
                        modifier = movableItemModifier,
                    )
                }
            } else {
                when (val tangemPayGroupUM = currentWallet.tangemPayGroupUM) {
                    is TangemPayGroupUM.Content -> tangemPayGroup(
                        groupUM = tangemPayGroupUM,
                        tangemPayComponent = tangemPayComponent,
                        tangemPayUM = currentWallet.tangemPayMainUM,
                        moneyAccountComponent = moneyAccountComponent,
                        moneyAccountUM = currentWallet.moneyAccountMainUM,
                        isBalanceHidden = isBalanceHidden,
                        modifier = movableItemModifier,
                    )
                    TangemPayGroupUM.Hidden -> {
                        tangemPay(
                            tangemPayComponent = tangemPayComponent,
                            tangemPayUM = currentWallet.tangemPayMainUM,
                            isBalanceHidden = isBalanceHidden,
                            modifier = itemModifier,
                        )

                        moneyAccount(
                            moneyAccountComponent = moneyAccountComponent,
                            moneyAccountUM = currentWallet.moneyAccountMainUM,
                            isBalanceHidden = isBalanceHidden,
                            modifier = itemModifier,
                        )
                    }
                }
            }

            polymarketWalletBlock(
                polymarketComponent = polymarketComponent,
                polymarketUM = currentWallet.polymarketWalletBlockUM,
                isBalanceHidden = isBalanceHidden,
                modifier = itemModifier,
            )

            tokensListItems2(
                walletTokensListUM = currentWallet.tokensListUM,
                modifier = movableItemModifier,
                isBalanceHidden = isBalanceHidden,
                isRedesignedAccountRowsEnabled = isRedesignedAccountRowsEnabled,
            )

            nftCollections2(state = currentWallet, itemModifier = itemModifier)

            organizeTokens2(
                state = currentWallet,
                itemModifier = itemModifier,
                onButtonBoundsChange = onOrganizeButtonBoundsChange,
            )
        }
    }
}