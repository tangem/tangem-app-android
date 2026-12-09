package com.tangem.features.earn.vault.impl.apy

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultApyPoint
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnApyPoint
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.vault.impl.supplier.FakeEarnVaultRepository
import com.tangem.test.core.ProvideTestModels
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultApyHistoryLoaderTest {

    private val marketId = EarnVaultMarketId(vaultId = "gteth", networkId = "ethereum")
    private var repository = FakeEarnVaultRepository()

    @BeforeEach
    fun setUp() {
        repository = FakeEarnVaultRepository().apply { apyHistory = history().right() }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN period id WHEN load THEN repository asked for its period`(model: PeriodModel) = runTest {
        // Act
        VaultApyHistoryLoader(repository).load(
            marketId = marketId,
            period = EarnPeriod(id = model.id, label = stringReference(model.id)),
            performanceFee = BigDecimal.ZERO,
        )

        // Assert
        assertThat(repository.apyHistoryRequests).containsExactly(marketId to model.expected)
    }

    @Test
    fun `GIVEN zone west of UTC WHEN load THEN points at local midnight of their day`() = runTest {
        // Arrange
        repository.apyHistory = history(
            points = listOf(EarnVaultApyPoint(date = LocalDate(2026, 11, 1), apy = BigDecimal("0.05"))),
            average = BigDecimal("0.05"),
        ).right()

        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal.ZERO, TimeZone.of("UTC-05:00"))

        // Assert
        val expected = EarnApyHistory(
            points = listOf(
                EarnApyPoint(
                    at = Instant.parse("2026-11-01T05:00:00Z"),
                    rate = EarnProductRate(fraction = BigDecimal("0.05"), type = EarnRateType.APY),
                ),
            ),
            average = BigDecimal("0.05"),
        )
        assertThat(actual.getOrNull()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN fee WHEN load THEN positive points before fee, negative as is and average of the shown points`() = runTest {
        // Arrange
        repository.apyHistory = history(
            points = listOf(
                EarnVaultApyPoint(date = LocalDate(2026, 11, 1), apy = BigDecimal("0.05")),
                EarnVaultApyPoint(date = LocalDate(2026, 11, 2), apy = BigDecimal("-0.01")),
            ),
            average = BigDecimal("0.05"),
        ).right()

        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal("0.15"), TimeZone.UTC)

        // Assert
        val expected = EarnApyHistory(
            points = listOf(
                EarnApyPoint(
                    at = Instant.parse("2026-11-01T00:00:00Z"),
                    rate = EarnProductRate(fraction = BigDecimal("0.05882352941176471"), type = EarnRateType.APY),
                ),
                EarnApyPoint(
                    at = Instant.parse("2026-11-02T00:00:00Z"),
                    rate = EarnProductRate(fraction = BigDecimal("-0.01"), type = EarnRateType.APY),
                ),
            ),
            average = BigDecimal("0.024411764705882355"),
        )
        assertThat(actual.getOrNull()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN empty history WHEN load THEN empty with null average`() = runTest {
        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal.ZERO)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(EarnApyHistory(points = emptyList(), average = null))
    }

    @Test
    fun `GIVEN repository Left WHEN load THEN Left`() = runTest {
        // Arrange
        repository.apyHistory = EarnVaultError.VaultUnavailable.left()

        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal.ZERO)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `GIVEN loader WHEN periods read THEN 1M 3M 6M with short month labels`() {
        // Act
        val actual = VaultApyPeriods.All

        // Assert
        assertThat(actual).containsExactly(
            EarnPeriod(id = "1M", label = resourceReference(R.string.earn_calculator_axis_months, wrappedList(1))),
            EarnPeriod(id = "3M", label = resourceReference(R.string.earn_calculator_axis_months, wrappedList(3))),
            EarnPeriod(id = "6M", label = resourceReference(R.string.earn_calculator_axis_months, wrappedList(6))),
        ).inOrder()
    }

    data class PeriodModel(val id: String, val expected: EarnVaultApyPeriod)

    private fun provideTestModels() = listOf(
        PeriodModel(id = "1M", expected = EarnVaultApyPeriod.ONE_MONTH),
        PeriodModel(id = "3M", expected = EarnVaultApyPeriod.THREE_MONTHS),
        PeriodModel(id = "6M", expected = EarnVaultApyPeriod.SIX_MONTHS),
        PeriodModel(id = "7D", expected = EarnVaultApyPeriod.ONE_MONTH),
    )

    private fun month() = EarnPeriod(id = "1M", label = stringReference("1M"))

    private fun history(points: List<EarnVaultApyPoint> = emptyList(), average: BigDecimal? = null) =
        EarnVaultApyHistory(
            points = points,
            averageApy = average,
            asOf = Instant.parse("2026-11-23T10:00:00Z"),
            isStale = false,
        )
}