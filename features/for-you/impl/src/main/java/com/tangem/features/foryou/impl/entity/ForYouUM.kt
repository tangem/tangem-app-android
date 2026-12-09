package com.tangem.features.foryou.impl.entity

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds.image.DeviceIconUM
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.accountrow.TangemAccountRow
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.ds2.segmentedcontrol.TangemSegmentedControl
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.foryou.impl.components.state.DonutChartUM
import com.tangem.features.foryou.impl.components.state.DonutSegmentColor
import com.tangem.features.foryou.impl.components.state.MarketChartUM
import com.tangem.features.foryou.impl.model.ForYouNotification
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * @property periodPickerUM period segmented control of the legacy layout, used while [isRedesignEnabled] is off
 * @property periodFilter period chip of the redesigned layout, used while [isRedesignEnabled] is on
 * @property portfolioFilter account chip of the portfolio review; with [isRedesignEnabled] off it filters
 * [earnOpportunities] too
 * @property earnPortfolioFilter account chip of the earn opportunities; filters only [earnOpportunities]. `null` (hidden)
 * with [isRedesignEnabled] off, and when the section has no rewards chart while all accounts are selected — a
 * narrowed selection keeps the chip, so it can always be reset
 * @property isRedesignEnabled earn rewards chart with its own account chip and the period chip layout
 */
internal data class ForYouUM(
    val portfolioReviewUM: PortfolioReviewUM,
    val earnOpportunities: EarnOpportunitiesUM,
    val notifications: ImmutableList<ForYouNotification>,
    @RemoveWithToggle(
        "AND_19861_FOR_YOU_PERIOD_DROPDOWN_ENABLED",
        "Replaced by periodDropdown, and by periodFilter in the AND_19862_EARN_OPPORTUNITIES_CHART_ENABLED layout",
    )
    val periodPickerUM: ImmutableList<TangemSegmentedControl.Item>,
    val periodFilter: ForYouPeriodFilterUM,
    val portfolioFilter: TangemFilterItemUM,
    val periodDropdown: ForYouPeriodDropdownUM? = null,
    val earnPortfolioFilter: TangemFilterItemUM?,
    @RemoveWithToggle("AND_19862_EARN_OPPORTUNITIES_CHART_ENABLED")
    val isRedesignEnabled: Boolean,
)

@Immutable
internal sealed interface PortfolioReviewUM {
    val tokenList: ImmutableList<ForYouTokenListItemUM>
    val marketChartUM: MarketChartUM

    data class Loading(
        override val tokenList: ImmutableList<ForYouTokenListItemUM>,
        override val marketChartUM: MarketChartUM.NoData,
    ) : PortfolioReviewUM

    data class Content(
        override val tokenList: ImmutableList<ForYouTokenListItemUM>,
        override val marketChartUM: MarketChartUM,
        val onAddFundsClick: (() -> Unit)?,
    ) : PortfolioReviewUM
}

/**
 * State of the earn-opportunities section. [tokenList] holds either the user's earn-eligible holdings
 * or top-earn suggestions, depending on which content state was picked (see
 * `ForYouEarnOpportunitiesConverter` for the selection rules).
 */
@Immutable
internal sealed interface EarnOpportunitiesUM {

    val tokenList: ImmutableList<ForYouWalletGroupUM>

    /** Skeleton rows shown until the first real emission. */
    data class Loading(
        override val tokenList: ImmutableList<ForYouWalletGroupUM>,
    ) : EarnOpportunitiesUM

    /**
     * @property subtitleRes section subtitle matching the picked state (nothing eligible / all active /
     * potential rewards)
     * @property potentialReward header value: the total projected yearly reward for eligible holdings,
     * or the best suggestion's rate when the user holds nothing eligible; `null` when not applicable
     * @property potentialRewardType label of [potentialReward]'s rate kind (APR/APY); only set alongside
     * a rate-based reward
     * @property rewardsChart breakdown of the potential rewards, shown instead of the subtitle; `null` in the
     * states without rewards of the user's own (nothing eligible / all active)
     */
    data class Content(
        override val tokenList: ImmutableList<ForYouWalletGroupUM>,
        @param:StringRes val subtitleRes: Int,
        val potentialReward: TextReference?,
        val potentialRewardType: TextReference?,
        val onAllEarnTokensClick: () -> Unit,
        val rewardsChart: EarnRewardsChartUM? = null,
    ) : EarnOpportunitiesUM
}

/**
 * Card of the earn-opportunities section: the potential rewards split over a ring, and their yearly total under
 * it.
 *
 * @property donutChart ring with the yearly total in its center
 * @property maxPotentialReward yearly total under the ring
 * @property onInfoClick opens the explanation of [maxPotentialReward]
 */
@Immutable
internal data class EarnRewardsChartUM(
    val donutChart: DonutChartUM.Loaded,
    val maxPotentialReward: TextReference,
    val onInfoClick: () -> Unit,
)

/**
 * Period chip of the portfolio review: shows the [selected] period and opens [options] on click.
 */
@Immutable
internal data class ForYouPeriodFilterUM(
    val selected: TextReference,
    val options: TangemMenu.UiState,
)

/**
 * A wallet section of the token list: an optional [header] row (the wallet name + device icon,
 * modelled on the portfolio selector's `WalletNameRow`) followed by its [items]. [header] is `null`
 * when the list is rendered flat (a single wallet, or a section that isn't grouped by wallet), in
 * which case no header row is drawn.
 */
@Immutable
internal data class ForYouWalletGroupUM(
    val header: ForYouWalletHeaderUM?,
    val items: ImmutableList<ForYouTokenListItemUM>,
)

@Immutable
internal data class ForYouWalletHeaderUM(
    val id: String,
    val name: TextReference,
    val deviceIcon: DeviceIconUM,
)

@Immutable
internal data class ForYouTokenListItemUM(
    val tokenRowUM: TangemTokenRowUM,
    val tokenList: ImmutableList<TangemTokenRowUM>,
    val isExpanded: Boolean,
    val isExpandable: Boolean,
    val segmentColor: DonutSegmentColor?,
    val accountRow: ForYouAccountRowUM? = null,
)

@Immutable
internal data class ForYouAccountRowUM(
    val state: TangemAccountRow.State,
    val avatar: TangemAvatar.UiState,
)

/**
 * Wraps a flat list of items in a single header-less group, for sections not grouped by wallet.

 * items" and "no groups" the same way.
 */
internal fun ImmutableList<ForYouTokenListItemUM>.asSingleForYouGroup(): ImmutableList<ForYouWalletGroupUM> =
    if (isEmpty()) persistentListOf() else persistentListOf(ForYouWalletGroupUM(header = null, items = this))