package com.tangem.feature.wallet.child.organizetokens.model.common

import com.tangem.feature.wallet.child.organizetokens.entity.OrganizeRowItemUM
import com.tangem.feature.wallet.child.organizetokens.entity.RoundingModeUM

internal fun List<OrganizeRowItemUM>.uniteItems(isAccountsMode: Boolean): List<OrganizeRowItemUM> {
    val items = this
    val lastItemIndex = items.lastIndex

    return items
        .asSequence()
        .mapIndexed { index, item ->
            val mode = when (index) {
                0 -> if (item is OrganizeRowItemUM.Placeholder) {
                    RoundingModeUM.None
                } else {
                    RoundingModeUM.Top()
                }
                lastItemIndex -> RoundingModeUM.Bottom()
                1 -> if (items.first() is OrganizeRowItemUM.Placeholder) {
                    RoundingModeUM.Top()
                } else {
                    RoundingModeUM.None
                }
                else -> when (item) {
                    is OrganizeRowItemUM.Placeholder -> RoundingModeUM.None
                    is OrganizeRowItemUM.Network -> if (isAccountsMode) {
                        RoundingModeUM.None
                    } else {
                        RoundingModeUM.Top(isShowGap = true)
                    }
                    is OrganizeRowItemUM.Token -> applyRoundingModeToToken(
                        isAccountsMode = isAccountsMode,
                        items = items,
                        index = index,
                        lastItemIndex = lastItemIndex,
                    )
                    is OrganizeRowItemUM.Portfolio -> RoundingModeUM.Top(isShowGap = true)
                }
            }

            item
                .updateRoundingMode(mode)
                .updateShadowVisibility(show = false)
        }.toList()
}

/**
 * Applying rounding to tokens
 *
 * If is in accounts mode without grouping
 * * PORTFOLIO
 * * TOKEN
 * * TOKEN          <- add rounding
 * * PORTFOLIO      index + 1 is PORTFOLIO
 *
 * If is in accounts mode with grouping
 * * PORTFOLIO
 * * PLACEHOLDER
 * * GROUPING
 * * TOKEN
 * * TOKEN          <- add rounding
 * * PLACEHOLDER    index + 1 is PLACEHOLDER
 * * PORTFOLIO      index + 2 is PORTFOLIO
 * * PLACEHOLDER
 *
 * If is not accounts mode without grouping
 * * TOKEN
 * * TOKEN          <- add rounding
 *
 * If is not accounts mode with grouping
 * * PLACEHOLDER
 * * GROUPING
 * * TOKEN
 * * TOKEN          <- add rounding
 * * PLACEHOLDER    index + 1 is PLACEHOLDER
 */
private fun applyRoundingModeToToken(
    isAccountsMode: Boolean,
    items: List<OrganizeRowItemUM>,
    index: Int,
    lastItemIndex: Int,
) = when {
    isAccountsMode && index + 1 < lastItemIndex &&
        (items[index + 1] is OrganizeRowItemUM.Portfolio ||
            items[index + 1] is OrganizeRowItemUM.Placeholder && items[index + 2] is OrganizeRowItemUM.Portfolio) -> {
        RoundingModeUM.Bottom(isShowGap = true)
    }
    (!isAccountsMode || index + 1 == lastItemIndex) && items[index + 1] is OrganizeRowItemUM.Placeholder -> {
        RoundingModeUM.Bottom(isShowGap = true)
    }
    else -> RoundingModeUM.None
}