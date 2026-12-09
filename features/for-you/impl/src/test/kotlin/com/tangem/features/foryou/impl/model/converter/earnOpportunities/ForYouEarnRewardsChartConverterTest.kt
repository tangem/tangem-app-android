package com.tangem.features.foryou.impl.model.converter.earnOpportunities

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.account.toUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.features.foryou.impl.R
import com.tangem.features.foryou.impl.components.state.DonutSegmentColor
import com.tangem.features.foryou.impl.model.converter.EarnOpportunities
import com.tangem.features.foryou.impl.model.converter.toForYouPercent
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.StringsSigns
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class ForYouEarnRewardsChartConverterTest {

    private val appCurrency: AppCurrency = AppCurrency.Default

    @Test
    fun `GIVEN no positive reward WHEN convert THEN no chart`() {
        // Arrange
        val earnData = accountEarn(derivationIndex = 1, name = "Main", reward = BigDecimal.ZERO)

        // Act
        val result = createConverter(isAccountsModeEnabled = true).convert(listOf(earnData))

        // Assert
        assertThat(result).isNull()
    }

    @Nested
    inner class Slices {

        @Test
        fun `GIVEN accounts mode on WHEN convert THEN one slice per account ranked by reward`() {
            // Arrange
            val small = accountEarn(derivationIndex = 1, name = "Small", reward = BigDecimal("25"))
            val big = accountEarn(derivationIndex = 2, name = "Big", reward = BigDecimal("75"))

            // Act
            val result = createConverter(isAccountsModeEnabled = true).convert(listOf(small, big))

            // Assert
            val segments = checkNotNull(result).donutChart.donutSegmentList
            assertThat(segments.map { it.title })
                .containsExactly(big.account.accountName.toUM().value, small.account.accountName.toUM().value)
                .inOrder()
            assertThat(segments.map { it.color }).containsExactly(DonutSegmentColor.Blue, DonutSegmentColor.Green)
                .inOrder()
            assertThat(segments.map { it.weight })
                .containsExactly(share(BigDecimal("75"), of = BigDecimal("100")), share(BigDecimal("25"), BigDecimal("100")))
                .inOrder()
            assertThat(segments.map { it.fiatValue })
                .containsExactly(yearly(BigDecimal("75")), yearly(BigDecimal("25")))
                .inOrder()
        }

        @Test
        fun `GIVEN accounts mode off WHEN convert THEN one slice per token named by the currency`() {
            // Arrange
            val earnData = createEarnOpportunities(
                earnCurrencies = mapOf(
                    tokenStatus(id = "eth", name = "Ethereum") to idleApyInfo(potentialRewards = BigDecimal("10")),
                    tokenStatus(id = "sol", name = "Solana") to idleApyInfo(potentialRewards = BigDecimal("30")),
                ),
                accountPotentialReward = BigDecimal("40"),
            )

            // Act
            val result = createConverter(isAccountsModeEnabled = false).convert(listOf(earnData))

            // Assert
            val segments = checkNotNull(result).donutChart.donutSegmentList
            assertThat(segments.map { it.title })
                .containsExactly(stringReference("Solana"), stringReference("Ethereum"))
                .inOrder()
        }

        @Test
        fun `GIVEN more than four rewarding accounts WHEN convert THEN the rest closes the ring as Other`() {
            // Arrange — 40 + 30 + 15 + 10 shown, 3 + 2 collapsed
            val rewards = listOf("40", "30", "15", "10", "3", "2").map(::BigDecimal)
            val earnData = rewards.mapIndexed { index, reward ->
                accountEarn(derivationIndex = index + 1, name = "Account $index", reward = reward)
            }

            // Act
            val result = createConverter(isAccountsModeEnabled = true).convert(earnData)

            // Assert
            val segments = checkNotNull(result).donutChart.donutSegmentList
            assertThat(segments).hasSize(5)
            val other = segments.last()
            assertThat(other.color).isEqualTo(DonutSegmentColor.Grey)
            assertThat(other.title).isEqualTo(resourceReference(R.string.common_other))
            assertThat(other.fiatValue).isEqualTo(yearly(BigDecimal("5")))
            assertThat(segments.sumOf { it.weight }).isEqualToIgnoringScale(BigDecimal.ONE)
        }
    }

    @Nested
    inner class ActivePositions {

        @Test
        fun `GIVEN active and idle currencies WHEN convert THEN total and slices count only idle rewards`() {
            // Arrange
            val mixed = createEarnOpportunities(
                account = MockAccounts.createAccount(derivationIndex = 1, name = "Mixed"),
                earnCurrencies = mapOf(
                    tokenStatus(id = "eth", name = "Ethereum") to idleApyInfo(potentialRewards = BigDecimal("10")),
                    tokenStatus(id = "sol", name = "Solana") to createEarnApyInfo(
                        isActive = true,
                        potentialRewards = BigDecimal("90"),
                    ),
                ),
                accountPotentialReward = BigDecimal("100"),
            )
            val idle = accountEarn(derivationIndex = 2, name = "Idle", reward = BigDecimal("30"))

            // Act
            val result = checkNotNull(createConverter(isAccountsModeEnabled = true).convert(listOf(mixed, idle)))

            // Assert
            assertThat(result.maxPotentialReward).isEqualTo(yearly(BigDecimal("40")))
            assertThat(result.donutChart.donutSegmentList.map { it.fiatValue })
                .containsExactly(yearly(BigDecimal("30")), yearly(BigDecimal("10")))
                .inOrder()
        }

        @Test
        fun `GIVEN only active currencies WHEN convert THEN no chart`() {
            // Arrange
            val active = createEarnOpportunities(
                earnCurrencies = mapOf(
                    tokenStatus(id = "eth", name = "Ethereum") to createEarnApyInfo(
                        isActive = true,
                        potentialRewards = BigDecimal("10"),
                    ),
                ),
                accountPotentialReward = BigDecimal("10"),
            )

            // Act
            val result = createConverter(isAccountsModeEnabled = true).convert(listOf(active))

            // Assert
            assertThat(result).isNull()
        }
    }

    @Nested
    inner class Totals {

        @Test
        fun `GIVEN rewards WHEN convert THEN ring center and the total under it show the yearly sum`() {
            // Arrange
            val earnData = listOf(
                accountEarn(derivationIndex = 1, name = "A", reward = BigDecimal("40")),
                accountEarn(derivationIndex = 2, name = "B", reward = BigDecimal("60")),
            )

            // Act
            val result = checkNotNull(createConverter(isAccountsModeEnabled = true).convert(earnData))

            // Assert
            assertThat(result.donutChart.totalAmount).isEqualTo(yearly(BigDecimal("100")))
            assertThat(result.maxPotentialReward).isEqualTo(yearly(BigDecimal("100")))
        }

        @Test
        fun `GIVEN balance hidden WHEN convert THEN totals are masked`() {
            // Arrange
            val earnData = listOf(accountEarn(derivationIndex = 1, name = "A", reward = BigDecimal("40")))

            // Act
            val result = checkNotNull(
                createConverter(isAccountsModeEnabled = true, isBalanceHidden = true).convert(earnData),
            )

            // Assert
            val masked = resourceReference(R.string.for_you_earn_per_year, wrappedList(StringsSigns.THREE_STARS))
            assertThat(result.maxPotentialReward).isEqualTo(masked)
            assertThat(result.donutChart.totalAmount).isEqualTo(masked)
        }

        @Test
        fun `GIVEN chart WHEN info clicked THEN callback is invoked`() {
            // Arrange
            var isInfoClicked = false
            val converter = createConverter(isAccountsModeEnabled = true, onInfoClick = { isInfoClicked = true })
            val earnData = listOf(accountEarn(derivationIndex = 1, name = "A", reward = BigDecimal("40")))

            // Act
            checkNotNull(converter.convert(earnData)).onInfoClick()

            // Assert
            assertThat(isInfoClicked).isTrue()
        }
    }

    private fun createConverter(
        isAccountsModeEnabled: Boolean,
        isBalanceHidden: Boolean = false,
        onInfoClick: () -> Unit = {},
    ) = ForYouEarnRewardsChartConverter(
        appCurrency = appCurrency,
        isAccountsModeEnabled = isAccountsModeEnabled,
        onInfoClick = onInfoClick,
        isBalanceHidden = isBalanceHidden,
    )

    private fun accountEarn(derivationIndex: Int, name: String, reward: BigDecimal): EarnOpportunities =
        createEarnOpportunities(
            account = MockAccounts.createAccount(derivationIndex = derivationIndex, name = name),
            earnCurrencies = mapOf(
                tokenStatus(id = "token-$derivationIndex", name = name) to idleApyInfo(potentialRewards = reward),
            ),
            accountPotentialReward = reward,
        )

    private fun idleApyInfo(potentialRewards: BigDecimal) =
        createEarnApyInfo(isActive = false, potentialRewards = potentialRewards)

    private fun tokenStatus(id: String, name: String) = createStatus(
        createEarnCurrency(tokenId = id, currencyId = id, name = name),
        createRowLoadedValue(),
    )

    private fun share(value: BigDecimal, of: BigDecimal): BigDecimal? = value.toForYouPercent(of)

    private fun yearly(amount: BigDecimal): TextReference = resourceReference(
        id = R.string.for_you_earn_per_year,
        formatArgs = wrappedList(
            amount.format { fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol) },
        ),
    )
}