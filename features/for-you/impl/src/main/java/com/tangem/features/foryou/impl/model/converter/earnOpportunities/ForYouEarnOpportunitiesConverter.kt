package com.tangem.features.foryou.impl.model.converter.earnOpportunities

import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.EarnTopToken
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.features.earn.api.overview.EarnOverviews
import com.tangem.features.foryou.impl.entity.EarnOpportunitiesUM
import com.tangem.features.foryou.impl.entity.ForYouEarnOpportunitiesType
import com.tangem.features.foryou.impl.entity.ForYouWalletHeaderUM
import com.tangem.features.foryou.impl.model.ForYouSelectedPortfolio
import com.tangem.features.foryou.impl.model.converter.EarnOpportunities
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.converter.Converter
import com.tangem.utils.extensions.orZero
import java.math.BigDecimal

/**
 * Builds the For You earn-opportunities section. For every portfolio currency it resolves an earn rate
 * (see [ForYouEarnApyResolver]) and keeps only tokens that could earn (positive fiat balance) or already do
 * (active yield supply / stake).
 *
 * The section state is then picked from the result:
 * - nothing is earn-eligible → [ForYouEarnOpportunitiesNoTokensConverter] (suggests [topEarnTokens]);
 * - every eligible token already earns → [ForYouEarnOpportunitiesTokensActiveConverter]
 *   (suggests [topEarnTokens] the user is not earning on yet);
 * - otherwise → [ForYouEarnOpportunitiesPotentialRewardsConverter] (per-account potential rewards,
 *   accounts sorted by reward descending).
 */
@Suppress("LongParameterList")
internal class ForYouEarnOpportunitiesConverter(
    private val appCurrency: AppCurrency,
    private val isAccountsModeEnabled: Boolean,
    private val expandClick: (assetId: String) -> Unit,
    private val yieldSupplyAvailability: Map<String, BigDecimal>,
    private val yieldStakingAvailability: Map<CryptoCurrency, StakingAvailability>,
    private val earnOverviews: Map<UserWalletId, EarnOverviews>,
    private val topEarnTokens: EarnTopToken?,
    private val onTokenClick: (UserWalletId?, CryptoCurrency, ForYouEarnOpportunitiesType) -> Unit,
    private val onAllEarnTokensClick: () -> Unit,
    private val onMaxPotentialRewardsInfoClick: () -> Unit,
    @RemoveWithToggle("AND_19862_EARN_OPPORTUNITIES_CHART_ENABLED")
    private val isRewardsChartEnabled: Boolean,
    private val walletHeaders: Map<UserWalletId, ForYouWalletHeaderUM>,
    private val isBalanceHidden: Boolean = false,
) : Converter<ForYouSelectedPortfolio, EarnOpportunitiesUM> {

    private val earnApyResolver = ForYouEarnApyResolver(
        yieldSupplyApy = yieldSupplyAvailability,
        stakingAvailability = yieldStakingAvailability,
        earnOverviews = earnOverviews,
    )

    override fun convert(value: ForYouSelectedPortfolio): EarnOpportunitiesUM {
        val data = value.accountCryptoCurrencyStatuses
            .groupBy { it.account }
            .mapNotNull { (account, accountStatuses) ->
                val tokenList = accountStatuses.mapNotNull { accountCryptoCurrencyStatus ->
                    val cryptoCurrencyStatus = accountCryptoCurrencyStatus.status
                    earnApyResolver.resolveEligible(userWalletId = account.userWalletId, status = cryptoCurrencyStatus)
                        ?.let { earn -> cryptoCurrencyStatus to earn }
                }

                if (tokenList.isEmpty()) return@mapNotNull null

                val accountPotentialReward = tokenList.sumOf { (_, earn) ->
                    earn.potentialRewards.orZero()
                }

                EarnOpportunities(
                    userWalletId = account.userWalletId,
                    account = account,
                    earnCurrencies = tokenList.toMap(),
                    accountPotentialReward = accountPotentialReward,
                )
            }
            .sortedByDescending { it.accountPotentialReward }

        return when {
            data.isEmpty() -> {
                ForYouEarnOpportunitiesNoTokensConverter(
                    topEarnTokens = topEarnTokens,
                    onTokenClick = onTokenClick,
                    onAllEarnTokensClick = onAllEarnTokensClick,
                ).convert(data)
            }
            data.all { earn -> earn.earnCurrencies.all { entry -> entry.value.isActive } } -> {
                ForYouEarnOpportunitiesTokensActiveConverter(
                    topEarnTokens = topEarnTokens,
                    onTokenClick = onTokenClick,
                    onAllEarnTokensClick = onAllEarnTokensClick,
                ).convert(data)
            }
            else -> {
                ForYouEarnOpportunitiesPotentialRewardsConverter(
                    appCurrency = appCurrency,
                    isAccountsModeEnabled = isAccountsModeEnabled,
                    expandClick = expandClick,
                    onTokenClick = onTokenClick,
                    onAllEarnTokensClick = onAllEarnTokensClick,
                    onMaxPotentialRewardsInfoClick = onMaxPotentialRewardsInfoClick,
                    isRewardsChartEnabled = isRewardsChartEnabled,
                    walletHeaders = walletHeaders,
                    isBalanceHidden = isBalanceHidden,
                ).convert(data)
            }
        }
    }
}