package com.tangem.features.tangempay.ui

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.ui.decorations.RoundedItemGroupGlowRing
import com.tangem.core.ui.decorations.roundedShapeItemDecoration
import com.tangem.core.ui.ds2.accountrow.TangemAccountRow
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.expandable.EXPANDABLE_ROW_REVEAL_DURATION_MILLIS
import com.tangem.core.ui.ds2.expandable.ExpandableRowRevealItem
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_sign_usd_20
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.features.tangempay.main.impl.R
import com.tangem.features.tangempay.ui.state.TangemPayGroupUM
import com.tangem.features.tangempay.ui.state.TangemPayAccountsBlockUM
import kotlinx.coroutines.flow.StateFlow

private const val GROUP_KEY = "TangemPayGroup"
private const val TANGEM_PAY_KEY = "TangemPayAccount"
private const val MONEY_ACCOUNT_KEY = "MoneyAccount"
private const val MONEY_ACCOUNT_EUR_KEY = "MoneyAccountEur"
private val GROUP_RADIUS = 24.dp
private val ITEM_TOP_PADDING = 12.dp

internal fun LazyListScope.tangemPayAccountsBlockItems(
    state: StateFlow<TangemPayAccountsBlockUM>,
    isBalanceHidden: Boolean,
    modifier: Modifier,
    moneyAccountRow: @Composable (currency: MoneyAccountCurrency, isGrouped: Boolean, modifier: Modifier) -> Unit,
) {
    item(key = GROUP_KEY, contentType = GROUP_KEY) {
        val blockUM by state.collectAsStateWithLifecycle()
        val groupUM = blockUM.group as? TangemPayGroupUM.Content ?: return@item
        TangemPayGroupHeader(
            groupUM = groupUM,
            childrenCount = blockUM.groupChildrenCount(),
            isBalanceHidden = isBalanceHidden,
            modifier = modifier,
        )
    }
    item(key = TANGEM_PAY_KEY, contentType = TANGEM_PAY_KEY) {
        val blockUM by state.collectAsStateWithLifecycle()
        when (val groupUM = blockUM.group) {
            is TangemPayGroupUM.Content -> GroupChild(
                groupUM = groupUM,
                index = 0,
                childrenCount = blockUM.groupChildrenCount(),
                modifier = modifier,
            ) {
                TangemPayMainBlockContent(
                    state = blockUM.payment,
                    isBalanceHidden = isBalanceHidden,
                    isGrouped = true,
                )
            }
            TangemPayGroupUM.Hidden -> TangemPayMainBlockContent(
                state = blockUM.payment,
                isBalanceHidden = isBalanceHidden,
                isGrouped = false,
                modifier = modifier.padding(top = ITEM_TOP_PADDING),
            )
        }
    }
    MoneyAccountCurrency.entries.forEach { currency ->
        item(key = moneyAccountKey(currency), contentType = MONEY_ACCOUNT_KEY) {
            val blockUM by state.collectAsStateWithLifecycle()
            val currencyIndex = blockUM.moneyAccountCurrencies.indexOf(currency)
            if (currencyIndex == -1) return@item
            when (val groupUM = blockUM.group) {
                is TangemPayGroupUM.Content -> GroupChild(
                    groupUM = groupUM,
                    index = currencyIndex + 1,
                    childrenCount = blockUM.groupChildrenCount(),
                    modifier = modifier,
                ) {
                    moneyAccountRow(currency, true, Modifier)
                }
                TangemPayGroupUM.Hidden -> moneyAccountRow(
                    currency,
                    false,
                    modifier.padding(top = ITEM_TOP_PADDING),
                )
            }
        }
    }
}

private fun moneyAccountKey(currency: MoneyAccountCurrency): String = when (currency) {
    MoneyAccountCurrency.USD -> MONEY_ACCOUNT_KEY
    MoneyAccountCurrency.EUR -> MONEY_ACCOUNT_EUR_KEY
}

private fun TangemPayAccountsBlockUM.groupChildrenCount(): Int = 1 + moneyAccountCurrencies.size

@Composable
private fun TangemPayGroupHeader(
    groupUM: TangemPayGroupUM.Content,
    childrenCount: Int,
    isBalanceHidden: Boolean,
    modifier: Modifier = Modifier,
) {
    val effectiveLastIndex by animateIntAsState(
        targetValue = if (groupUM.isExpanded) childrenCount else 0,
        animationSpec = if (groupUM.isExpanded) {
            snap()
        } else {
            snap(delayMillis = EXPANDABLE_ROW_REVEAL_DURATION_MILLIS)
        },
        label = "tangemPayGroupLastIndex",
    )
    val backgroundColor = groupBackgroundColor(groupUM.isActionRequired)
    GroupSlice(
        groupUM = groupUM,
        currentIndex = 0,
        lastIndex = effectiveLastIndex,
        modifier = modifier
            .padding(top = ITEM_TOP_PADDING)
            .roundedShapeItemDecoration(
                currentIndex = 0,
                radius = GROUP_RADIUS,
                addDefaultPadding = false,
                lastIndex = effectiveLastIndex,
                backgroundColor = backgroundColor,
                groupKey = groupUM.id,
            ),
    ) {
        TangemAccountRow(
            avatar = TangemAvatar.UiState.Icon(
                imageVector = Icons.ic_sign_usd_20,
                appearance = TangemAvatar.Appearance.Neutral,
                shape = TangemAvatar.Shape.RoundedSquare,
            ),
            title = groupUM.title,
            label = groupUM.label,
            balance = groupUM.balance,
            balanceBottom = {
                if (groupUM.balance != null) {
                    Text(
                        text = groupUM.balanceCaption.resolveReference(),
                        style = TangemTheme.typography3.caption.medium,
                        color = TangemTheme.colors3.text.secondary,
                        maxLines = 1,
                    )
                }
            },
            isBalanceHidden = isBalanceHidden,
            isBalanceFlickering = groupUM.isBalanceFlickering,
            showCompactBalance = false,
            isExpanded = groupUM.isExpanded,
            collapseContentDescription = stringResourceSafe(id = R.string.common_hide),
            onClick = groupUM.onClick,
            isExpandable = true,
            shape = RectangleShape,
            labelColor = if (groupUM.isActionRequired) {
                TangemTheme.colors3.text.status.warning
            } else {
                TangemTheme.colors3.text.secondary
            },
            backgroundColor = backgroundColor,
        )
    }
}

@Composable
private fun LazyItemScope.GroupChild(
    groupUM: TangemPayGroupUM.Content,
    index: Int,
    childrenCount: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val currentIndex = index + 1
    ExpandableRowRevealItem(
        isExpanded = groupUM.isExpanded,
        index = index,
        count = childrenCount,
        modifier = modifier
            .animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
            .roundedShapeItemDecoration(
                radius = GROUP_RADIUS,
                currentIndex = currentIndex,
                addDefaultPadding = false,
                lastIndex = childrenCount,
                backgroundColor = groupBackgroundColor(groupUM.isActionRequired),
                groupKey = groupUM.id,
            ),
    ) {
        GroupSlice(groupUM = groupUM, currentIndex = currentIndex, lastIndex = childrenCount, content = content)
    }
}

@Composable
private fun GroupSlice(
    groupUM: TangemPayGroupUM.Content,
    currentIndex: Int,
    lastIndex: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier) {
        content()
        if (groupUM.isActionRequired) {
            RoundedItemGroupGlowRing(
                groupKey = groupUM.id,
                currentIndex = currentIndex,
                lastIndex = lastIndex,
                variant = TangemGlowRing.Variant.Warning,
                cornerRadius = GROUP_RADIUS,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun groupBackgroundColor(isActionRequired: Boolean): Color = if (isActionRequired) {
    TangemTheme.colors3.bg.status.warningSubtle
} else {
    TangemTheme.colors3.bg.secondary
}