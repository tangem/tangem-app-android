package com.tangem.features.earn.vault.impl.rate

import com.google.common.truth.Truth.assertThat
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.product.DefaultEarnProjection
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class VaultRatesTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BeforeFee {

        @ParameterizedTest
        @ProvideTestModels
        fun beforeFee(model: BeforeFeeModel) {
            // Act
            val actual = beforeFee(apy = model.apy, performanceFee = model.fee)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            BeforeFeeModel(BigDecimal("0.05"), BigDecimal("0.15"), BigDecimal("0.05882352941176471")),
            BeforeFeeModel(BigDecimal("-0.01"), BigDecimal("0.15"), BigDecimal("-0.01")),
            BeforeFeeModel(BigDecimal("0"), BigDecimal("0.15"), BigDecimal("0")),
            BeforeFeeModel(BigDecimal("0.05"), BigDecimal("0"), BigDecimal("0.05")),
            BeforeFeeModel(BigDecimal("0.05"), BigDecimal("1"), BigDecimal("0.05")),
        )
    }

    @Nested
    inner class DisplayedRate {

        @Test
        fun `GIVEN current apy and fee WHEN displayedRate THEN apy before fee`() {
            // Arrange
            val market = MockEarnVault.createMarket(
                currentApy = BigDecimal("0.05"),
                performanceFee = BigDecimal("0.15"),
            )

            // Act
            val actual = market.displayedRate()

            // Assert
            val expected = EarnProductRate(fraction = BigDecimal("0.05882352941176471"), type = EarnRateType.APY)
            assertThat(actual).isEqualTo(expected)
        }

        @Test
        fun `GIVEN no current apy WHEN displayedRate THEN null`() {
            // Arrange
            val market = MockEarnVault.createMarket(currentApy = null)

            // Act
            val actual = market.displayedRate()

            // Assert
            assertThat(actual).isNull()
        }
    }

    @Nested
    inner class Projection {

        @Test
        fun `GIVEN projection apy and fee WHEN projection THEN raw rate`() {
            // Arrange
            val market = MockEarnVault.createMarket(
                projectionApy = BigDecimal("0.04"),
                performanceFee = BigDecimal("0.15"),
            )

            // Act
            val actual = market.projection()

            // Assert
            assertThat(actual).isEqualTo(DefaultEarnProjection(BigDecimal("0.04")))
        }

        @Test
        fun `GIVEN no projection apy WHEN projection THEN null`() {
            // Arrange
            val market = MockEarnVault.createMarket(projectionApy = null)

            // Act
            val actual = market.projection()

            // Assert
            assertThat(actual).isNull()
        }
    }
}

internal data class BeforeFeeModel(val apy: BigDecimal, val fee: BigDecimal, val expected: BigDecimal)