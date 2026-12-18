package com.tangem.features.earn.vault.impl.product

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.navigation.EarnNavigationAction
import com.tangem.features.earn.product.api.product.EarnPositionSummary
import com.tangem.features.earn.product.api.product.EarnProductCard
import com.tangem.features.earn.product.api.product.EarnProductSummary
import com.tangem.features.earn.product.api.product.EarnRisk
import com.tangem.features.earn.product.api.product.ProductAvailability
import com.tangem.features.earn.product.api.rate.EarnRateBadgeConverter
import com.tangem.features.earn.product.api.session.EarnAction
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

internal class VaultSummaryConverterTest {

    private val badgeConverter: EarnRateBadgeConverter = mockk()
    private val converter = VaultSummaryConverter(badgeConverter)
    private val currency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)

    @BeforeEach
    fun resetMocks() {
        clearMocks(badgeConverter)
        every { badgeConverter.convertOrNotAvailable(RATE, EarnRateType.APY) } returns RATE_TEXT
        every { badgeConverter.convertOrNotAvailable(null, EarnRateType.APY) } returns NO_RATE_TEXT
    }

    @Test
    fun `GIVEN two markets of one currency WHEN convert THEN two summaries ordered by vault id`() {
        // Arrange
        val snapshot = snapshot(state("b"), state("a"))

        // Act
        val actual = converter.convert(snapshot)

        // Assert
        assertThat(actual).containsExactly(currency.id, listOf(summary("a"), summary("b")))
    }

    @Test
    fun `GIVEN market without rate WHEN convert THEN summary has null rate and not available text`() {
        // Act
        val actual = summaryOf(state("a", currentApy = null))

        // Assert
        assertThat(actual).isEqualTo(summary("a", rate = null, rateText = NO_RATE_TEXT))
    }

    @Test
    fun `GIVEN deposits disabled WHEN convert THEN unavailable`() {
        // Act
        val actual = summaryOf(state("a", isDepositsEnabled = false))

        // Assert
        assertThat(actual).isEqualTo(summary("a", availability = ProductAvailability.Unavailable))
    }

    @Test
    fun `GIVEN stale market WHEN convert THEN summary source is only cache`() {
        // Act
        val actual = summaryOf(state("a", isStale = true))

        // Assert
        assertThat(actual).isEqualTo(summary("a", source = StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN loading position WHEN loadingCurrencies THEN currency is loading`() {
        // Arrange
        val snapshot = snapshot(state("a", position = VaultPositionState.Loading), state("b"))

        // Act
        val actual = converter.loadingCurrencies(snapshot)

        // Assert
        assertThat(actual).containsExactly(currency.id)
    }

    @Test
    fun `GIVEN no loading positions WHEN loadingCurrencies THEN empty`() {
        // Act
        val actual = converter.loadingCurrencies(snapshot(state("a")))

        // Assert
        assertThat(actual).isEmpty()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Position {

        @ParameterizedTest
        @ProvideTestModels
        fun position(model: PositionModel) {
            // Act
            val actual = summaryOf(state("a", position = model.state))

            // Assert
            assertThat(actual).isEqualTo(summary("a", position = model.expected, onClickAction = model.expectedAction))
        }

        private fun provideTestModels(): List<PositionModel> {
            val held = VaultTestFactory.createPosition(balance = BigDecimal("2"))
            val pendingOnly = VaultTestFactory.createPosition(
                balance = BigDecimal.ZERO,
                pendingWithdraw = BigDecimal.ONE,
            )
            val heldWithPending = VaultTestFactory.createPosition(
                balance = BigDecimal("2"),
                pendingWithdraw = BigDecimal("0.5"),
            )
            val empty = VaultTestFactory.createPosition(balance = BigDecimal.ZERO)
            return listOf(
                PositionModel(
                    state = VaultPositionState.Loaded(held),
                    expected = EarnPositionSummary(BigDecimal("2")),
                    expectedAction = EarnNavigationAction.OpenPosition,
                ),
                PositionModel(
                    state = VaultPositionState.Loaded(pendingOnly),
                    expected = EarnPositionSummary(BigDecimal.ONE),
                    expectedAction = EarnNavigationAction.OpenPosition,
                ),
                PositionModel(
                    state = VaultPositionState.Loaded(heldWithPending),
                    expected = EarnPositionSummary(BigDecimal("2.5")),
                    expectedAction = EarnNavigationAction.OpenPosition,
                ),
                PositionModel(state = VaultPositionState.Loaded(empty)),
                PositionModel(state = VaultPositionState.Unknown(held), expected = EarnPositionSummary(null)),
                PositionModel(state = VaultPositionState.Unknown(empty)),
                PositionModel(state = VaultPositionState.Unknown(null)),
                PositionModel(state = VaultPositionState.None),
                PositionModel(state = VaultPositionState.Loading),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Card {

        @ParameterizedTest
        @ProvideTestModels
        fun withdrawals(model: WithdrawalsModel) {
            // Act
            val actual = summaryOf(state("a", withdrawalPeriod = model.period)).card?.withdrawals

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN market name with token symbol prefix WHEN convert THEN label drops the prefix`() {
            // Act
            val actual = summaryOf(state("a", name = "ETH Enhanced Yield")).card?.label

            // Assert
            assertThat(actual).isEqualTo(
                resourceReference(R.string.earn_yield_picker_card_vault_label, wrappedList("Enhanced Yield")),
            )
        }

        @Test
        fun `GIVEN market name with token symbol prefix WHEN convert THEN title is the vault without the prefix`() {
            // Act
            val actual = summaryOf(state("a", name = "ETH Enhanced Yield")).title

            // Assert
            assertThat(actual).isEqualTo(
                resourceReference(R.string.earn_vault_info_title, wrappedList("Enhanced Yield")),
            )
        }

        @Test
        fun `GIVEN wallet symbol differs from the market token WHEN convert THEN title drops the token prefix`() {
            // Arrange
            val named = state("a", name = "WETH Enhanced Yield")
            val state = named.copy(market = named.market.copy(token = named.market.token.copy(symbol = "WETH")))

            // Act
            val actual = summaryOf(state).title

            // Assert
            assertThat(actual).isEqualTo(
                resourceReference(R.string.earn_vault_info_title, wrappedList("Enhanced Yield")),
            )
        }

        @Test
        fun `GIVEN market name without token symbol prefix WHEN convert THEN label keeps the name`() {
            // Act
            val actual = summaryOf(state("a", name = "Enhanced Yield")).card?.label

            // Assert
            assertThat(actual).isEqualTo(
                resourceReference(R.string.earn_yield_picker_card_vault_label, wrappedList("Enhanced Yield")),
            )
        }

        private fun provideTestModels() = listOf(
            WithdrawalsModel(period = Duration.ZERO, expected = INSTANT),
            WithdrawalsModel(period = (-1).hours, expected = INSTANT),
            WithdrawalsModel(period = 1.hours, expected = days(1)),
            WithdrawalsModel(period = 24.hours, expected = days(1)),
            WithdrawalsModel(period = 25.hours, expected = days(2)),
            WithdrawalsModel(period = 72.hours, expected = days(3)),
        )

        private fun days(count: Int) = pluralReference(
            id = R.plurals.earn_yield_picker_card_withdrawal_days,
            count = count,
            formatArgs = wrappedList(count),
        )
    }

    data class WithdrawalsModel(val period: Duration, val expected: TextReference)

    data class PositionModel(
        val state: VaultPositionState,
        val expected: EarnPositionSummary? = null,
        val expectedAction: EarnAction = EarnNavigationAction.OpenPicker,
    )

    private fun state(
        vaultId: String,
        currentApy: BigDecimal? = BigDecimal("0.05"),
        isDepositsEnabled: Boolean = true,
        isStale: Boolean = false,
        position: VaultPositionState = VaultPositionState.None,
        name: String = vaultId,
        withdrawalPeriod: Duration = Duration.ZERO,
    ): VaultMarketState = VaultTestFactory.createMarketState(
        currency = currency,
        market = MockEarnVault.createMarket(
            vaultId = vaultId,
            name = name,
            withdrawalPeriod = withdrawalPeriod,
            currentApy = currentApy,
            isDepositsEnabled = isDepositsEnabled,
            isStale = isStale,
        ),
        position = position,
    )

    private fun snapshot(vararg states: VaultMarketState) = VaultSnapshot(
        markets = states.associateBy { VaultMarketKey(it.currency.id, it.market.id.vaultId) },
        source = StatusSource.ACTUAL,
    )

    private fun summaryOf(state: VaultMarketState): EarnProductSummary =
        converter.convert(snapshot(state)).getValue(currency.id).single()

    private fun summary(
        vaultId: String,
        rate: EarnProductRate? = RATE,
        rateText: TextReference = RATE_TEXT,
        availability: ProductAvailability = ProductAvailability.Available,
        position: EarnPositionSummary? = null,
        onClickAction: EarnAction = EarnNavigationAction.OpenPicker,
        source: StatusSource = StatusSource.ACTUAL,
    ) = EarnProductSummary(
        productId = EarnProductId("vault:$vaultId"),
        rateText = rateText,
        risk = EarnRisk.Low,
        availability = availability,
        rate = rate,
        position = position,
        source = source,
        onClickAction = onClickAction,
        title = resourceReference(R.string.earn_vault_info_title, wrappedList(vaultId)),
        card = EarnProductCard(
            label = resourceReference(R.string.earn_yield_picker_card_vault_label, wrappedList(vaultId)),
            withdrawals = INSTANT,
        ),
    )

    private companion object {
        val RATE = EarnProductRate(fraction = BigDecimal("0.05"), type = EarnRateType.APY)
        val RATE_TEXT = stringReference("APY 5.00%")
        val NO_RATE_TEXT = stringReference("APY N/A")
        val INSTANT = resourceReference(R.string.earn_yield_picker_card_instant_withdrawals)
    }
}