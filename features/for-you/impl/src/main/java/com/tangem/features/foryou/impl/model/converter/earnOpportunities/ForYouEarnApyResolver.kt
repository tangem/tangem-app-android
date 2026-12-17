package com.tangem.features.foryou.impl.model.converter.earnOpportunities

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.earn.EarnRewardType
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.earn.EarnRate
import com.tangem.domain.staking.earn.ResolveEarnRateUseCase
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.model.common.RewardType
import com.tangem.features.earn.api.overview.EarnOverviews
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.foryou.impl.entity.ForYouEarnOpportunitiesType
import com.tangem.features.foryou.impl.model.converter.EarnApyInfo
import com.tangem.utils.isNullOrZero
import java.math.BigDecimal

/**
 * Resolves the earn rate of a portfolio currency: the Earn product overview when the currency has one, otherwise
 * the plain staking or Yield Mode rate.
 *
 * @property yieldSupplyApy APY in percent per yield-supply key
 * @property stakingAvailability staking availability per currency
 * @property earnOverviews Earn product overviews per wallet
 */
internal class ForYouEarnApyResolver(
    private val yieldSupplyApy: Map<String, BigDecimal>,
    private val stakingAvailability: Map<CryptoCurrency, StakingAvailability>,
    private val earnOverviews: Map<UserWalletId, EarnOverviews>,
) {

    private val resolveEarnRateUseCase = ResolveEarnRateUseCase()

    /** The rate of a currency that could earn (has a fiat balance) or already does, `null` for any other. */
    fun resolveEligible(userWalletId: UserWalletId, status: CryptoCurrencyStatus): EarnApyInfo? {
        val earn = resolveEarnOverviewApy(status = status, overviews = earnOverviews[userWalletId])
            ?: resolveEarnApy(status = status)
            ?: return null

        return earn.takeUnless { status.value.fiatAmount.isNullOrZero() && !earn.isActive }
    }

    /**
     * The banner marks a currency with Earn products; a headline alone also exists for plain
     * Staking and Yield Mode rates, which keep their own rows.
     */
    private fun resolveEarnOverviewApy(status: CryptoCurrencyStatus, overviews: EarnOverviews?): EarnApyInfo? {
        val overview = overviews?.get(status.currency.id) ?: return null
        val banner = overview.banner ?: return null
        val headline = overview.headline ?: return null
        val rate = headline.rate ?: return null

        return EarnApyInfo(
            isActive = headline.isActive,
            apy = rate.fraction,
            potentialRewards = status.value.fiatAmount?.multiply(rate.fraction),
            type = ForYouEarnOpportunitiesType.Earn(
                activeRoute = headline.route.takeIf { headline.isActive },
                shouldOpenYieldSheet = headline.isActive && banner.productCount > 1,
                rewardType = rate.type.toEarnRewardType(),
            ),
        )
    }

    private fun resolveEarnApy(status: CryptoCurrencyStatus): EarnApyInfo? {
        val earnRate = resolveEarnRateUseCase(
            currencyStatus = status,
            yieldSupplyApy = yieldSupplyApy,
            stakingAvailability = stakingAvailability,
        ) ?: return null

        return EarnApyInfo(
            isActive = earnRate.isActive,
            apy = earnRate.apy,
            potentialRewards = status.value.fiatAmount?.multiply(earnRate.apy),
            type = when (val source = earnRate.source) {
                is EarnRate.Source.YieldSupply -> ForYouEarnOpportunitiesType.YieldSupply(
                    apy = source.apyPercent.toPlainString(),
                    rewardType = EarnRewardType.APY,
                )
                is EarnRate.Source.Staking -> ForYouEarnOpportunitiesType.Staking(
                    integrationID = source.integrationId,
                    rewardType = when (source.rewardType) {
                        RewardType.APY -> EarnRewardType.APY
                        RewardType.APR -> EarnRewardType.APR
                        RewardType.UNKNOWN -> EarnRewardType.APY
                    },
                )
            },
        )
    }

    private fun EarnRateType.toEarnRewardType(): EarnRewardType = when (this) {
        EarnRateType.APY -> EarnRewardType.APY
        EarnRateType.APR -> EarnRewardType.APR
    }
}