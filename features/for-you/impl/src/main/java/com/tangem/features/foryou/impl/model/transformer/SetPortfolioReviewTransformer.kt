package com.tangem.features.foryou.impl.model.transformer

import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.features.foryou.impl.entity.ForYouUM
import com.tangem.features.foryou.impl.entity.PortfolioReviewUM
import com.tangem.features.foryou.impl.model.ForYouNotification
import com.tangem.features.foryou.impl.model.ForYouSelectedPortfolio
import com.tangem.features.foryou.impl.model.converter.portfolioReview.ForYouPortfolioReviewConverter
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.persistentListOf

/**
 * Applies one portfolio-review emission to the [ForYouUM] state: sets the pre-built portfolio-review section (see
 * [ForYouPortfolioReviewConverter]) and its account chip, and derives the outdated-data notification from the
 * selected portfolio's aggregate total-balance source. The earn-opportunities section has a selection of its own
 * and is set by [SetEarnOpportunitiesTransformer].
 *
 * The period filter is left as-is, so a refresh never resets the user's period selection.
 *
 * The converter builds every item collapsed (the sentiment badge is baked in for the selected period by
 * [ForYouPortfolioReviewConverter]); the current expanded-assets selection is re-applied here, read through the
 * [expandedAssetIds] provider at transform time — not captured at conversion time — so a data refresh racing an
 * expand click cannot revert the expansion.
 */
internal class SetPortfolioReviewTransformer(
    private val selectedPortfolio: ForYouSelectedPortfolio,
    private val portfolioReviewUM: PortfolioReviewUM,
    private val portfolioFilter: TangemFilterItemUM,
    private val expandedAssetIds: () -> Set<String>,
) : Transformer<ForYouUM> {

    override fun transform(prevState: ForYouUM): ForYouUM {
        val loadedBalance = selectedPortfolio.totalFiatBalance as? TotalFiatBalance.Loaded
        return prevState.copy(
            notifications = if (loadedBalance?.source == StatusSource.ONLY_CACHE) {
                persistentListOf(ForYouNotification.UsedOutdatedData)
            } else {
                persistentListOf()
            },
            portfolioReviewUM = portfolioReviewUM.applyExpandedAssets(expandedAssetIds()),
            portfolioFilter = portfolioFilter,
        )
    }
}