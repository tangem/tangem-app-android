package com.tangem.features.polymarket.impl.main.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketBridgeAsset
import com.tangem.domain.polymarket.model.PolymarketBridgeError
import com.tangem.domain.polymarket.model.PolymarketChainFamily
import com.tangem.domain.polymarket.model.PolymarketDepositNetwork
import com.tangem.domain.polymarket.model.PolymarketDepositTarget
import com.tangem.domain.polymarket.model.PolymarketDepositToken
import com.tangem.features.polymarket.impl.common.funding.RequisitesState
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionWithdrawAvailabilityTest {

    private val bridgeRepository: PolymarketBridgeRepository = mockk()
    private val requisites = MutableStateFlow<RequisitesState>(RequisitesState.Loading)

    @BeforeEach
    fun resetMocks() {
        clearMocks(bridgeRepository)
        requisites.value = RequisitesState.Loading
        coEvery { bridgeRepository.refreshSupportedAssets() } returns listOf(POLYGON_USDC).right()
    }

    @Test
    fun `GIVEN requisites loading WHEN observed THEN withdraw is loading`() = runTest {
        // Arrange
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.LOADING)
    }

    @Test
    fun `GIVEN requisites ready WHEN observed THEN withdraw is available without asking the bridge`() = runTest {
        // Arrange
        val availability = createAvailability()

        // Act
        requisites.value = READY
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        coVerify(exactly = 0) { bridgeRepository.refreshSupportedAssets() }
    }

    @Test
    fun `GIVEN requisites failed and polygon usdc listed WHEN observed THEN withdraw is available`() = runTest {
        // Arrange
        val availability = createAvailability()

        // Act
        requisites.value = RequisitesState.Failed
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
    }

    @Test
    fun `GIVEN requisites failed and supported assets failed WHEN observed THEN withdraw is unavailable`() = runTest {
        // Arrange
        coEvery { bridgeRepository.refreshSupportedAssets() } returns PolymarketBridgeError.Network.left()
        val availability = createAvailability()

        // Act
        requisites.value = RequisitesState.Failed
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
    }

    @Test
    fun `GIVEN requisites failed and polygon usdc unlisted WHEN observed THEN withdraw is unavailable`() = runTest {
        // Arrange
        coEvery { bridgeRepository.refreshSupportedAssets() } returns listOf(
            POLYGON_USDC.copy(chainId = "8453", chainName = "Base"),
            POLYGON_USDC.copy(tokenAddress = "0x2791bca1f2de4661ed88a30c99a7a9449aa84174"),
        ).right()
        val availability = createAvailability()

        // Act
        requisites.value = RequisitesState.Failed
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
    }

    @Test
    fun `GIVEN polygon usdc listed in another case WHEN requisites failed THEN withdraw is available`() = runTest {
        // Arrange
        coEvery { bridgeRepository.refreshSupportedAssets() } returns listOf(
            POLYGON_USDC.copy(tokenAddress = PolymarketContracts.USDC_TOKEN_ADDRESS.uppercase()),
        ).right()
        val availability = createAvailability()

        // Act
        requisites.value = RequisitesState.Failed
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
    }

    @Test
    fun `GIVEN withdraw unavailable WHEN retried THEN supported assets are requested again`() = runTest {
        // Arrange
        coEvery { bridgeRepository.refreshSupportedAssets() } returns PolymarketBridgeError.Network.left()
        val availability = createAvailability()
        requisites.value = RequisitesState.Failed
        runCurrent()
        coEvery { bridgeRepository.refreshSupportedAssets() } returns listOf(POLYGON_USDC).right()

        // Act
        availability.retryIfUnavailable()
        runCurrent()

        // Assert
        coVerify(exactly = 2) { bridgeRepository.refreshSupportedAssets() }
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
    }

    @Test
    fun `GIVEN withdraw available WHEN retried THEN the bridge is not asked again`() = runTest {
        // Arrange
        val availability = createAvailability()
        requisites.value = RequisitesState.Failed
        runCurrent()

        // Act
        availability.retryIfUnavailable()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { bridgeRepository.refreshSupportedAssets() }
    }

    private fun TestScope.createAvailability() = PredictionWithdrawAvailability(
        bridgeRepository = bridgeRepository,
        requisites = requisites,
        scope = backgroundScope,
    )

    private companion object {
        val POLYGON_USDC = PolymarketBridgeAsset(
            chainId = PolymarketContracts.CHAIN_ID.toString(),
            chainName = "Polygon",
            tokenSymbol = "USDC",
            tokenAddress = PolymarketContracts.USDC_TOKEN_ADDRESS,
            decimals = 6,
            minCheckoutUsd = BigDecimal(2),
        )

        val READY = RequisitesState.Ready(
            target = PolymarketDepositTarget(
                network = PolymarketDepositNetwork(
                    chainId = PolymarketContracts.CHAIN_ID.toString(),
                    chainName = "Polygon",
                    family = PolymarketChainFamily.EVM,
                    address = "0xrequisites",
                    tokens = emptyList(),
                ),
                token = PolymarketDepositToken(
                    symbol = "USDC",
                    address = PolymarketContracts.USDC_TOKEN_ADDRESS,
                    decimals = 6,
                    minCheckoutUsd = BigDecimal(2),
                ),
            ),
            options = emptyList(),
        )
    }
}