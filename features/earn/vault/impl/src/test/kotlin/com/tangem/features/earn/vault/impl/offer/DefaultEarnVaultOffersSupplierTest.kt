package com.tangem.features.earn.vault.impl.offer

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.earn.offer.EarnVaultOffer
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultCurator
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.models.earn.EarnVaultRisk
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.earn.EarnTokenVault
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class DefaultEarnVaultOffersSupplierTest {

    private val toggles: EarnFeatureToggles = mockk()
    private val repository: EarnVaultRepository = mockk()
    private val markets = MutableStateFlow<List<EarnVaultMarket>?>(null)

    private val supplier = DefaultEarnVaultOffersSupplier(toggles = toggles, repository = repository)

    @BeforeEach
    fun setUp() {
        clearMocks(toggles, repository)
        markets.value = null
        every { toggles.isGauntletVaultEnabled } returns true
        every { repository.marketsFlow() } returns markets
        coEvery { repository.updateMarkets() } returns Unit.right()
    }

    @Test
    fun `GIVEN markets not read WHEN offersFlow THEN emits null`() = runTest {
        // Act
        val actual = supplier.offersFlow().first()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN markets WHEN offersFlow THEN offers those taking deposits, stale included, with the APY before fee`() = runTest {
        // Arrange
        markets.value = listOf(
            MockEarnVault.createMarket(
                vaultId = "gteth",
                name = "Gauntlet WETH Core",
                currentApy = BigDecimal("0.018"),
                performanceFee = BigDecimal("0.1"),
                risk = EarnVaultRisk.MEDIUM,
                isStale = true,
            ),
            MockEarnVault.createMarket(vaultId = "closed", isDepositsEnabled = false),
        )

        // Act
        val actual = supplier.offersFlow().first()

        // Assert
        assertThat(actual).containsExactly(
            EarnVaultOffer(
                vault = EarnTokenVault(
                    vaultId = "gteth",
                    productId = EarnProductId("vault:gteth"),
                    name = "Gauntlet WETH Core",
                    risk = EarnVaultRisk.MEDIUM,
                    isGauntlet = false,
                ),
                networkId = "ethereum",
                apy = BigDecimal("0.02"),
                tokenSymbol = "ETH",
                tokenAddress = null,
                decimals = 18,
            ),
        )
    }

    @Test
    fun `GIVEN no APY and another curator WHEN offersFlow THEN the offer has no APY and is not Gauntlet`() = runTest {
        // Arrange
        markets.value = listOf(
            MockEarnVault.createMarket(currentApy = null, risk = EarnVaultRisk.UNKNOWN).copy(
                curator = EarnVaultCurator(name = "Steakhouse", url = "https://steakhouse"),
            ),
        )

        // Act
        val actual = supplier.offersFlow().first()

        // Assert
        assertThat(actual).containsExactly(
            EarnVaultOffer(
                vault = EarnTokenVault(
                    vaultId = "gteth",
                    productId = EarnProductId("vault:gteth"),
                    name = "gteth",
                    risk = EarnVaultRisk.UNKNOWN,
                    isGauntlet = false,
                ),
                networkId = "ethereum",
                apy = null,
                tokenSymbol = "ETH",
                tokenAddress = null,
                decimals = 18,
            ),
        )
    }

    @Test
    fun `GIVEN the vault feature on WHEN refresh THEN markets are updated`() = runTest {
        // Act
        supplier.refresh()

        // Assert
        coVerify(exactly = 1) { repository.updateMarkets() }
    }
}