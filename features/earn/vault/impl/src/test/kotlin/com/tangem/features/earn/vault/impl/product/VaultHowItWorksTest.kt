package com.tangem.features.earn.vault.impl.product

import com.google.common.truth.Truth.assertThat
import com.tangem.common.TangemBlogUrlBuilder
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.styledStringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultToken
import com.tangem.features.earn.product.api.product.EarnHowItWorks
import com.tangem.features.earn.product.api.product.EarnTextBlock
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultHowItWorksTest {

    @BeforeAll
    fun mockDurationFormat() {
        mockkObject(VaultDurationFormat)
        listOf(1.hours, 2.hours, 30.minutes, 1.minutes).forEach { duration ->
            every { VaultDurationFormat.format(duration) } returns duration.toString()
        }
    }

    @AfterAll
    fun unmockDurationFormat() {
        unmockkObject(VaultDurationFormat)
    }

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
                        title = resourceReference(R.string.earn_vault_how_it_works_deposit_once_title),
                        description = resourceReference(
                            R.string.earn_vault_how_it_works_deposit_once_text,
                            wrappedList("Curator"),
                        ),
                    ),
                    EarnTextBlock(
                        title = resourceReference(R.string.earn_vault_how_it_works_curated_title),
                        description = resourceReference(
                            R.string.earn_vault_how_it_works_curated_text,
                            wrappedList("Curator", "ETH"),
                        ),
                    ),
                    EarnTextBlock(
                        title = resourceReference(R.string.earn_how_it_works_watch_it_grow_title),
                        description = resourceReference(
                            R.string.earn_vault_how_it_works_fee_text,
                            wrappedList("15%"),
                        ),
                    ),
                    EarnTextBlock(
                        title = resourceReference(R.string.earn_vault_how_it_works_always_yours_title),
                        description = resourceReference(R.string.earn_vault_how_it_works_always_yours_text),
                    ),
                    EarnTextBlock(
                        title = resourceReference(R.string.earn_how_it_works_take_it_back_title),
                        description = withLock(withdrawal = takeItBack(72), lock = "1h"),
                    ),
                ),
                footnote = resourceReference(
                    id = R.string.earn_vault_how_it_works_curated_by,
                    formatArgs = wrappedList(
                        styledStringReference(value = "Curator", spanStyleReference = VaultTexts.curatorNameStyle),
                    ),
                ),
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
                description = resourceReference(
                    R.string.earn_vault_how_it_works_fees_text,
                    wrappedList("15%", "1%"),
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
        TakeItBackModel(withdrawalPeriod = 72.hours, unitLock = Duration.ZERO, expected = takeItBack(72)),
        TakeItBackModel(withdrawalPeriod = 1.hours, unitLock = Duration.ZERO, expected = takeItBack(1)),
        TakeItBackModel(withdrawalPeriod = 90.minutes, unitLock = Duration.ZERO, expected = takeItBack(2)),
        TakeItBackModel(withdrawalPeriod = Duration.ZERO, unitLock = Duration.ZERO, expected = takeItBackInstant()),
        TakeItBackModel(
            withdrawalPeriod = Duration.ZERO,
            unitLock = 2.hours,
            expected = withLock(withdrawal = takeItBackInstant(), lock = "2h"),
        ),
        TakeItBackModel(
            withdrawalPeriod = 24.hours,
            unitLock = 30.minutes,
            expected = withLock(withdrawal = takeItBack(24), lock = "30m"),
        ),
        TakeItBackModel(
            withdrawalPeriod = 24.hours,
            unitLock = 1.minutes,
            expected = withLock(withdrawal = takeItBack(24), lock = "1m"),
        ),
    )

    private fun takeItBack(hours: Int) =
        pluralReference(R.plurals.earn_vault_how_it_works_take_it_back_text, hours, wrappedList(hours))

    private fun takeItBackInstant() = resourceReference(R.string.earn_vault_how_it_works_take_it_back_instant_text)

    private fun withLock(withdrawal: TextReference, lock: String) = combinedReference(
        withdrawal,
        stringReference(" "),
        resourceReference(R.string.earn_vault_how_it_works_lock_text, wrappedList(lock)),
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