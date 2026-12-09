package com.tangem.features.foryou.impl.model.converter.portfolioReview

import com.tangem.common.ui.account.toUM
import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.foryou.impl.R
import com.tangem.features.foryou.impl.model.ForYouSelectedPortfolio
import com.tangem.utils.converter.Converter

/**
 * Builds the portfolio-selector filter chip shown next to the "Portfolio review" title from the
 * accounts the user picked in the selector.
 *
 * The chip state encodes whether the portfolio is filtered at all:
 * - nothing picked, or every available account picked — the portfolio is unfiltered, so the chip is
 *   [TangemFilterItemUM.Inactive] and only invites the user to narrow the selection down;
 * - exactly one account — [TangemFilterItemUM.Active] showing that account's name, so the user sees
 *   *which* account they are looking at;
 * - several accounts — [TangemFilterItemUM.Active] showing the generic "Accounts" label with the
 *   number of picked accounts as the counter, since no single name would describe the selection.
 *
 * "Every available account picked" is decided by comparing [ForYouSelectedPortfolio.selectedAccounts] with
 * [ForYouSelectedPortfolio.totalAccountsCount].
 *
 * @property onClick invoked when the chip is tapped — opens the portfolio selector
 * @property onClearClick invoked when the trailing cross of an active chip is tapped — resets the
 * selection back to all accounts
 * @property id chip identity; each section's chip has its own, see [ID] and [EARN_ID]
 */
internal class ForYouPortfolioFilterConverter(
    private val onClick: () -> Unit,
    private val onClearClick: () -> Unit,
    private val id: String = ID,
) : Converter<ForYouSelectedPortfolio, TangemFilterItemUM> {

    override fun convert(value: ForYouSelectedPortfolio): TangemFilterItemUM {
        val selectedAccounts = value.selectedAccounts

        return when {
            selectedAccounts.isEmpty() -> {
                TangemFilterItemUM.Inactive(
                    id = id,
                    label = resourceReference(R.string.common_select_account),
                    onClick = onClick,
                )
            }
            selectedAccounts.size == value.totalAccountsCount -> {
                TangemFilterItemUM.Inactive(
                    id = id,
                    label = resourceReference(R.string.common_all_accounts),
                    onClick = onClick,
                )
            }
            selectedAccounts.size == 1 -> TangemFilterItemUM.Active(
                id = id,
                value = selectedAccounts.first().accountName.toUM().value,
                onClick = onClick,
                onClearClick = onClearClick,
            )
            else -> TangemFilterItemUM.Active(
                id = id,
                value = resourceReference(R.string.common_accounts),
                counter = selectedAccounts.size,
                onClick = onClick,
                onClearClick = onClearClick,
            )
        }
    }

    companion object {

        /**
         * Stable identity of the portfolio-review chip, shared with the initial [TangemFilterItemUM.Loading]
         * built in `ForYouModel`. Keeping one id across all states lets the chip keep its press state while
         * the selection changes.
         */
        const val ID = "portfolio_selector"

        /** Stable identity of the earn-opportunities chip; see [ID]. */
        const val EARN_ID = "earn_portfolio_selector"
    }
}