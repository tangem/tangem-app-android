package com.tangem.domain.models.yield.supply

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.balance.BalanceContribution
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class YieldSupplyContributionExtTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldSupply {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN contributions WHEN yieldSupply THEN an active yield contribution`(
            model: YieldSupplyModel,
        ) {
            // Act
            val actual = value(contributions = model.contributions).yieldSupply

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            YieldSupplyModel(
                name = "contribution only",
                contributions = listOf(yieldSupply(positionStatus)),
                expected = positionStatus,
            ),
            YieldSupplyModel(name = "none", contributions = emptyList(), expected = null),
            YieldSupplyModel(
                name = "inactive contribution, initialized",
                contributions = listOf(yieldSupply(inactiveStatus(isInitialized = true))),
                expected = null,
            ),
            YieldSupplyModel(
                name = "inactive contribution, no module",
                contributions = listOf(yieldSupply(inactiveStatus(isInitialized = false))),
                expected = null,
            ),
            YieldSupplyModel(
                name = "another contribution type only",
                contributions = listOf(OtherContribution),
                expected = null,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldSupplySource {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN contributions WHEN yieldSupplySource THEN source of the yield contribution or null`(
            model: SourceModel,
        ) {
            // Act
            val actual = value(model.contributions).yieldSupplySource

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SourceModel(contributions = emptyList(), expected = null),
            SourceModel(contributions = listOf(OtherContribution), expected = null),
            SourceModel(
                contributions = listOf(yieldSupply(positionStatus, StatusSource.CACHE)),
                expected = StatusSource.CACHE,
            ),
            SourceModel(
                contributions = listOf(OtherContribution, yieldSupply(positionStatus, StatusSource.ONLY_CACHE)),
                expected = StatusSource.ONLY_CACHE,
            ),
            SourceModel(
                contributions = listOf(yieldSupply(inactiveStatus(isInitialized = true), StatusSource.CACHE)),
                expected = StatusSource.CACHE,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ActiveYieldSupplySource {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN contributions WHEN activeYieldSupplySource THEN source of an active yield supply or null`(
            model: SourceModel,
        ) {
            // Act
            val actual = value(model.contributions).activeYieldSupplySource

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SourceModel(contributions = emptyList(), expected = null),
            SourceModel(contributions = listOf(OtherContribution), expected = null),
            SourceModel(
                contributions = listOf(yieldSupply(positionStatus, StatusSource.ACTUAL)),
                expected = StatusSource.ACTUAL,
            ),
            SourceModel(
                contributions = listOf(yieldSupply(positionStatus, StatusSource.CACHE)),
                expected = StatusSource.CACHE,
            ),
            SourceModel(
                contributions = listOf(yieldSupply(inactiveStatus(isInitialized = true), StatusSource.CACHE)),
                expected = null,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsSpendableAmountActual {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN network and yield sources WHEN isSpendableAmountActual THEN both must be actual`(
            model: SpendableActualModel,
        ) {
            // Act
            val actual = value(contributions = model.contributions, networkSource = model.networkSource)
                .isSpendableAmountActual

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SpendableActualModel(
                name = "actual network, no yield",
                networkSource = StatusSource.ACTUAL,
                contributions = emptyList(),
                expected = true,
            ),
            SpendableActualModel(
                name = "cached network, no yield",
                networkSource = StatusSource.CACHE,
                contributions = emptyList(),
                expected = false,
            ),
            SpendableActualModel(
                name = "actual network, active position actual",
                networkSource = StatusSource.ACTUAL,
                contributions = listOf(yieldSupply(positionStatus, StatusSource.ACTUAL)),
                expected = true,
            ),
            SpendableActualModel(
                name = "actual network, active position cached",
                networkSource = StatusSource.ACTUAL,
                contributions = listOf(yieldSupply(positionStatus, StatusSource.ONLY_CACHE)),
                expected = false,
            ),
            SpendableActualModel(
                name = "actual network, inactive position cached: nothing folded",
                networkSource = StatusSource.ACTUAL,
                contributions = listOf(yieldSupply(inactiveStatus(isInitialized = true), StatusSource.CACHE)),
                expected = true,
            ),
        )
    }

    data class SpendableActualModel(
        val name: String,
        val networkSource: StatusSource,
        val contributions: List<BalanceContribution>,
        val expected: Boolean,
    ) {
        override fun toString(): String = name
    }

    data class YieldSupplyModel(
        val name: String,
        val contributions: List<BalanceContribution>,
        val expected: YieldSupplyStatus?,
    ) {
        override fun toString(): String = name
    }

    data class SourceModel(val contributions: List<BalanceContribution>, val expected: StatusSource?)

    private fun yieldSupply(status: YieldSupplyStatus, source: StatusSource = StatusSource.ACTUAL) =
        YieldSupplyContribution(status = status, source = source)

    private fun value(
        contributions: List<BalanceContribution>,
        networkSource: StatusSource = StatusSource.ACTUAL,
    ): CryptoCurrencyStatus.Value {
        return CryptoCurrencyStatus.Loaded(
            amount = BigDecimal.TEN,
            fiatAmount = BigDecimal.TEN,
            fiatRate = BigDecimal.ONE,
            priceChange = BigDecimal.ZERO,
            hasCurrentNetworkTransactions = false,
            pendingTransactions = emptySet(),
            networkAddress = NetworkAddress.Single(
                defaultAddress = NetworkAddress.Address(value = "0x1", type = NetworkAddress.Address.Type.Primary),
            ),
            sources = CryptoCurrencyStatus.Sources(networkSource = networkSource),
            contributions = contributions,
        )
    }

    private object OtherContribution : BalanceContribution {
        override val source: StatusSource = StatusSource.CACHE
        override fun totalDeltaCryptoAmount(): BigDecimal = BigDecimal.ZERO
    }

    private companion object {

        val positionStatus = YieldSupplyStatus(
            isActive = true,
            isInitialized = true,
            isAllowedToSpend = false,
            effectiveProtocolBalance = BigDecimal("7"),
        )

        fun inactiveStatus(isInitialized: Boolean) = YieldSupplyStatus(
            isActive = false,
            isInitialized = isInitialized,
            isAllowedToSpend = isInitialized,
            effectiveProtocolBalance = null,
        )
    }
}