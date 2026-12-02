package com.tangem.features.earn.vault.impl.product

import com.google.common.truth.Truth.assertThat
import com.tangem.common.TangemBlogUrlBuilder
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultToken
import com.tangem.features.earn.product.api.product.EarnHowItWorks
import com.tangem.features.earn.product.api.product.EarnTextBlock
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultHowItWorksTest {

    @Test
    fun `GIVEN market WHEN vaultHowItWorks THEN five steps, curator footnote and learn more article`() {
        // Arrange
        val market = MockEarnVault.createMarket(
            performanceFee = BigDecimal("0.15"),
            withdrawalPeriod = 72.hours,
            unitLock = 1.hours,
        )

        // Act
        val actual = vaultHowItWorks(market)

        // Assert
        assertThat(actual).isEqualTo(
            EarnHowItWorks(
                title = resourceReference(R.string.earn_how_it_works_title),
                entries = listOf(
                    EarnTextBlock(
                        title = stringReference("Deposit once"),
                        description = stringReference("One tap of your card. Curator takes it from there."),
                    ),
                    EarnTextBlock(
                        title = stringReference("Professionally curated"),
                        description = stringReference(
                            "Curator runs an audited ETH strategy with strict risk limits. Your ETH stays ETH.",
                        ),
                    ),
                    EarnTextBlock(
                        title = resourceReference(R.string.earn_how_it_works_watch_it_grow_title),
                        description = stringReference("A 15% performance fee is taken from the yield you earn."),
                    ),
                    EarnTextBlock(
                        title = stringReference("Always yours"),
                        description = stringReference(
                            "Self-custodial. Your assets stay on-chain and only your card can move them.",
                        ),
                    ),
                    EarnTextBlock(
                        title = resourceReference(R.string.earn_how_it_works_take_it_back_title),
                        description = withLock(withdrawal = hours(72), lock = hours(1)),
                    ),
                ),
                footnote = stringReference("Audited strategy curated by Curator"),
                learnMore = TangemBlogUrlBuilder.Post.EthEnhancedYield,
            ),
        )
    }

    @Test
    fun `GIVEN management fee WHEN vaultHowItWorks THEN fee step names both fees`() {
        // Arrange
        val market = MockEarnVault.createMarket(
            performanceFee = BigDecimal("0.15"),
            managementFee = BigDecimal("0.01"),
        )

        // Act
        val actual = vaultHowItWorks(market).entries[FEES_STEP]

        // Assert
        assertThat(actual).isEqualTo(
            EarnTextBlock(
                title = resourceReference(R.string.earn_how_it_works_watch_it_grow_title),
                description = stringReference(
                    "A 15% performance fee is taken from the yield you earn, " +
                        "and a 1% yearly management fee from your vault position.",
                ),
            ),
        )
    }

    @Test
    fun `GIVEN token market WHEN vaultHowItWorks THEN no learn more article`() {
        // Arrange
        val market = MockEarnVault.createMarket(contractAddress = USDC_ADDRESS).copy(
            token = EarnVaultToken(symbol = "USDC", contractAddress = USDC_ADDRESS, decimals = 6),
        )

        // Act
        val actual = vaultHowItWorks(market).learnMore

        // Assert
        assertThat(actual).isNull()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN withdrawal period and unit lock WHEN vaultHowItWorks THEN take it back step matches`(
        model: TakeItBackModel,
    ) {
        // Arrange
        val market = MockEarnVault.createMarket(
            withdrawalPeriod = model.withdrawalPeriod,
            unitLock = model.unitLock,
        )

        // Act
        val actual = vaultHowItWorks(market).entries[TAKE_IT_BACK_STEP]

        // Assert
        assertThat(actual).isEqualTo(
            EarnTextBlock(
                title = resourceReference(R.string.earn_how_it_works_take_it_back_title),
                description = model.expected,
            ),
        )
    }

    private fun provideTestModels() = listOf(
        TakeItBackModel(withdrawalPeriod = 72.hours, unitLock = Duration.ZERO, expected = withoutLock(hours(72))),
        TakeItBackModel(withdrawalPeriod = 1.hours, unitLock = Duration.ZERO, expected = withoutLock(hours(1))),
        TakeItBackModel(withdrawalPeriod = 90.minutes, unitLock = Duration.ZERO, expected = withoutLock(hours(2))),
        TakeItBackModel(
            withdrawalPeriod = Duration.ZERO,
            unitLock = Duration.ZERO,
            expected = stringReference("Withdraw whenever you like. Withdrawals are usually instant."),
        ),
        TakeItBackModel(
            withdrawalPeriod = Duration.ZERO,
            unitLock = 2.hours,
            expected = combinedReference(
                stringReference(
                    "Withdraw whenever you like. Withdrawals are usually instant. " +
                        "After each deposit, withdrawals are locked for ",
                ),
                hours(2),
                stringReference("."),
            ),
        ),
        TakeItBackModel(
            withdrawalPeriod = 24.hours,
            unitLock = 30.minutes,
            expected = withLock(withdrawal = hours(24), lock = stringReference("30 minutes")),
        ),
        TakeItBackModel(
            withdrawalPeriod = 24.hours,
            unitLock = 1.minutes,
            expected = withLock(withdrawal = hours(24), lock = stringReference("1 minute")),
        ),
    )

    private fun hours(count: Int) = pluralReference(R.plurals.common_hours, count, wrappedList(count))

    private fun withoutLock(withdrawal: TextReference) = combinedReference(
        stringReference("Withdraw whenever you like. A withdrawal completes within "),
        withdrawal,
        stringReference("."),
    )

    private fun withLock(withdrawal: TextReference, lock: TextReference) = combinedReference(
        stringReference("Withdraw whenever you like. A withdrawal completes within "),
        withdrawal,
        stringReference(". After each deposit, withdrawals are locked for "),
        lock,
        stringReference("."),
    )

    data class TakeItBackModel(
        val withdrawalPeriod: Duration,
        val unitLock: Duration,
        val expected: TextReference,
    )

    private companion object {
        const val FEES_STEP = 2
        const val TAKE_IT_BACK_STEP = 4
        const val USDC_ADDRESS = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
    }
}