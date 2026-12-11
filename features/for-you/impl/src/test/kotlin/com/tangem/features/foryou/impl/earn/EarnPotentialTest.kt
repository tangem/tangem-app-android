package com.tangem.features.foryou.impl.earn

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.earn.EarnRewardType
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.features.foryou.EarnPotential
import com.tangem.features.foryou.impl.createLoadedValue
import com.tangem.features.foryou.impl.createNetworkAddress
import com.tangem.features.foryou.impl.createStakedBalance
import com.tangem.features.foryou.impl.entity.ForYouEarnOpportunitiesType
import com.tangem.features.foryou.impl.model.converter.EarnApyInfo
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.createEarnCurrency
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.createStatus
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class EarnPotentialTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToEarnPotential {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN eligible holdings WHEN summed up THEN the potential matches`(model: EarnPotentialModel) {
            // Act
            val actual = model.holdings.toEarnPotential()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            EarnPotentialModel(holdings = emptyList(), expected = EarnPotential.Nothing),
            EarnPotentialModel(
                holdings = listOf(EarnHolding(isActive = true, idleYearlyRewards = BigDecimal.ZERO)),
                expected = EarnPotential.AllEarning,
            ),
            EarnPotentialModel(
                holdings = listOf(
                    EarnHolding(isActive = false, idleYearlyRewards = BigDecimal("5")),
                    EarnHolding(isActive = false, idleYearlyRewards = BigDecimal("2.5")),
                ),
                expected = EarnPotential.Available(yearlyRewards = BigDecimal("7.5"), isEarning = false),
            ),
            EarnPotentialModel(
                holdings = listOf(
                    EarnHolding(isActive = true, idleYearlyRewards = BigDecimal.ZERO),
                    EarnHolding(isActive = false, idleYearlyRewards = BigDecimal("3")),
                ),
                expected = EarnPotential.Available(yearlyRewards = BigDecimal("3"), isEarning = true),
            ),
            // A partly earning holding alone still leaves a balance to put to work
            EarnPotentialModel(
                holdings = listOf(EarnHolding(isActive = true, idleYearlyRewards = BigDecimal("4"))),
                expected = EarnPotential.Available(yearlyRewards = BigDecimal("4"), isEarning = true),
            ),
            // An idle part without a rate still keeps the card, adding nothing to the sum
            EarnPotentialModel(
                holdings = listOf(
                    EarnHolding(isActive = true, idleYearlyRewards = null),
                    EarnHolding(isActive = false, idleYearlyRewards = BigDecimal("3")),
                ),
                expected = EarnPotential.Available(yearlyRewards = BigDecimal("3"), isEarning = true),
            ),
            // Dust that would earn less than a cent leaves nothing to pitch: the card falls back to the best rate
            EarnPotentialModel(
                holdings = listOf(EarnHolding(isActive = false, idleYearlyRewards = BigDecimal.ZERO)),
                expected = EarnPotential.Nothing,
            ),
            // Dust next to a stake leaves nothing more to earn
            EarnPotentialModel(
                holdings = listOf(
                    EarnHolding(isActive = true, idleYearlyRewards = BigDecimal.ZERO),
                    EarnHolding(isActive = false, idleYearlyRewards = BigDecimal.ZERO),
                ),
                expected = EarnPotential.AllEarning,
            ),
            // A holding without a rate still keeps the card, adding nothing to the sum
            EarnPotentialModel(
                holdings = listOf(EarnHolding(isActive = false, idleYearlyRewards = null)),
                expected = EarnPotential.Available(yearlyRewards = BigDecimal.ZERO, isEarning = false),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToHolding {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a holding WHEN reduced THEN only its idle balance counts`(model: HoldingModel) {
            // Act
            val actual = model.earn.toHolding(createStatus(createEarnCurrency(), model.value))

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            HoldingModel(
                earn = earn(isActive = false, potentialRewards = BigDecimal("10")),
                value = createLoadedValue(amount = BigDecimal(2), fiatRate = BigDecimal(100)),
                expected = EarnHolding(isActive = false, idleYearlyRewards = BigDecimal("10")),
            ),
            // Dust: less than a cent a year is not counted
            HoldingModel(
                earn = earn(isActive = false, potentialRewards = BigDecimal("0.009")),
                value = createLoadedValue(amount = BigDecimal("0.0018"), fiatRate = BigDecimal(100)),
                expected = EarnHolding(isActive = false, idleYearlyRewards = BigDecimal.ZERO),
            ),
            HoldingModel(
                earn = earn(isActive = false, potentialRewards = null),
                value = createLoadedValue(amount = BigDecimal(2), fiatRate = BigDecimal(100)),
                expected = EarnHolding(isActive = false, idleYearlyRewards = null),
            ),
            // A stake sits on top of the amount: the 2 units next to it are idle (2 × 100 × 5%)
            HoldingModel(
                earn = earn(isActive = true),
                value = createLoadedValue(
                    amount = BigDecimal(2),
                    fiatRate = BigDecimal(100),
                    staking = createStakedBalance(staked = BigDecimal(1)),
                ),
                expected = EarnHolding(isActive = true, idleYearlyRewards = BigDecimal("10.00")),
            ),
            // Staked straight from the balance: only what exceeds the stake is idle (3 − 2 = 1, × 100 × 5%)
            HoldingModel(
                earn = earn(isActive = true),
                value = createLoadedValue(
                    amount = BigDecimal(3),
                    fiatRate = BigDecimal(100),
                    staking = createStakedBalance(staked = BigDecimal(2), isStakedIncludedInNetworkBalance = true),
                ),
                expected = EarnHolding(isActive = true, idleYearlyRewards = BigDecimal("5.00")),
            ),
            // Yield Mode keeps the supplied part inside the amount (3 − 1 = 2, × 100 × 5%)
            HoldingModel(
                earn = earn(isActive = true),
                value = yieldSupplyValue(amount = BigDecimal(3), supplied = BigDecimal(1)),
                expected = EarnHolding(isActive = true, idleYearlyRewards = BigDecimal("10.00")),
            ),
            HoldingModel(
                earn = earn(isActive = true),
                value = yieldSupplyValue(amount = BigDecimal(3), supplied = null),
                expected = EarnHolding(isActive = true, idleYearlyRewards = BigDecimal.ZERO),
            ),
            // A fee reserve: 0.001 × 100 × 5% is half a cent a year
            HoldingModel(
                earn = earn(isActive = true),
                value = createLoadedValue(
                    amount = BigDecimal("0.001"),
                    fiatRate = BigDecimal(100),
                    staking = createStakedBalance(staked = BigDecimal(1)),
                ),
                expected = EarnHolding(isActive = true, idleYearlyRewards = BigDecimal.ZERO),
            ),
            // No rate for the 2 units next to the stake: idle, of unknown worth
            HoldingModel(
                earn = earn(isActive = true),
                value = noQuoteValue(amount = BigDecimal(2), staked = BigDecimal(1)),
                expected = EarnHolding(isActive = true, idleYearlyRewards = null),
            ),
            // Staked straight from the balance with nothing next to it: no rate needed to know nothing is idle
            HoldingModel(
                earn = earn(isActive = true),
                value = noQuoteValue(amount = BigDecimal(2), staked = BigDecimal(2), isStakedIncluded = true),
                expected = EarnHolding(isActive = true, idleYearlyRewards = BigDecimal.ZERO),
            ),
        )

        private fun noQuoteValue(amount: BigDecimal, staked: BigDecimal, isStakedIncluded: Boolean = false) =
            CryptoCurrencyStatus.NoQuote(
                amount = amount,
                hasCurrentNetworkTransactions = false,
                pendingTransactions = emptySet(),
                networkAddress = createNetworkAddress(),
                sources = CryptoCurrencyStatus.Sources(),
                contributions = listOf(
                    createStakedBalance(staked = staked, isStakedIncludedInNetworkBalance = isStakedIncluded),
                ),
            )

        private fun yieldSupplyValue(amount: BigDecimal, supplied: BigDecimal?) = createLoadedValue(
            amount = amount,
            fiatRate = BigDecimal(100),
        ).copy(
            contributions = listOf(
                YieldSupplyContribution(
                    status = YieldSupplyStatus(
                        isActive = true,
                        isInitialized = true,
                        isAllowedToSpend = true,
                        effectiveProtocolBalance = supplied,
                    ),
                    source = StatusSource.ACTUAL,
                ),
            ),
        )

        private fun earn(isActive: Boolean, potentialRewards: BigDecimal? = null) = EarnApyInfo(
            isActive = isActive,
            apy = BigDecimal("0.05"),
            potentialRewards = potentialRewards,
            type = ForYouEarnOpportunitiesType.YieldSupply(apy = "5", rewardType = EarnRewardType.APY),
        )
    }

    data class EarnPotentialModel(val holdings: List<EarnHolding>, val expected: EarnPotential)

    data class HoldingModel(
        val earn: EarnApyInfo,
        val value: CryptoCurrencyStatus.Value,
        val expected: EarnHolding,
    )
}