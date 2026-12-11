package com.tangem.features.foryou.impl.model.transformer

import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.features.foryou.impl.entity.EarnOpportunitiesUM
import com.tangem.features.foryou.impl.entity.ForYouUM
import com.tangem.utils.transformer.Transformer

internal class SetEarnOpportunitiesTransformer(
    private val earnOpportunitiesUM: EarnOpportunitiesUM,
    private val portfolioFilter: TangemFilterItemUM?,
    private val expandedAssetIds: () -> Set<String>,
) : Transformer<ForYouUM> {

    override fun transform(prevState: ForYouUM): ForYouUM = prevState.copy(
        earnOpportunities = earnOpportunitiesUM.applyExpandedAssets(expandedAssetIds()),
        earnPortfolioFilter = portfolioFilter,
    )
}