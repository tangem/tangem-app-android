package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketBridgeAsset
import com.tangem.domain.polymarket.model.PolymarketBridgeError
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CheckPredictionWithdrawAvailabilityUseCaseTest {

    private val bridgeRepository: PolymarketBridgeRepository = mockk()

    private val useCase = CheckPredictionWithdrawAvailabilityUseCase(bridgeRepository = bridgeRepository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(bridgeRepository)
        coEvery { bridgeRepository.refreshSupportedAssets() } returns listOf(POLYGON_USDC).right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN supported assets WHEN checked THEN withdraw is available only with polygon usdc listed`(
        model: AssetsModel,
    ) = runTest {
        // Arrange
        coEvery { bridgeRepository.refreshSupportedAssets() } returns model.assets

        // Act
        val actual = useCase(accountStatus = activeStatus(depositAddress = DEPOSIT_ADDRESS))

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideStatusModels")
    fun `GIVEN no confirmed deposit wallet WHEN checked THEN withdraw is unavailable without asking the bridge`(
        model: StatusModel,
    ) = runTest {
        // Act
        val actual = useCase(accountStatus = model.status)

        // Assert
        assertThat(actual).isFalse()
        coVerify(exactly = 0) { bridgeRepository.refreshSupportedAssets() }
    }

    private fun provideTestModels() = listOf(
        AssetsModel(assets = listOf(POLYGON_USDC).right(), expected = true),
        AssetsModel(
            assets = listOf(POLYGON_USDC.copy(tokenAddress = PolymarketContracts.USDC_TOKEN_ADDRESS.uppercase())).right(),
            expected = true,
        ),
        AssetsModel(assets = listOf(POLYGON_USDC.copy(minCheckoutUsd = null)).right(), expected = true),
        AssetsModel(assets = listOf(POLYGON_USDC.copy(chainId = "8453", chainName = "Base")).right(), expected = false),
        AssetsModel(assets = listOf(POLYGON_USDC.copy(tokenAddress = BRIDGED_USDC)).right(), expected = false),
        AssetsModel(assets = emptyList<PolymarketBridgeAsset>().right(), expected = false),
        AssetsModel(assets = PolymarketBridgeError.Network.left(), expected = false),
    )

    private fun provideStatusModels() = listOf(
        StatusModel(status = activeStatus(depositAddress = null)),
        StatusModel(status = PredictionAccountStatusValue.Loading),
        StatusModel(status = PredictionAccountStatusValue.NotOnboarded),
        StatusModel(status = PredictionAccountStatusValue.Onboarded(source = StatusSource.ACTUAL)),
        StatusModel(status = PredictionAccountStatusValue.Error.OnboardingFailed),
        StatusModel(status = PredictionAccountStatusValue.Error.Unavailable),
    )

    data class AssetsModel(
        val assets: Either<PolymarketBridgeError, List<PolymarketBridgeAsset>>,
        val expected: Boolean,
    )

    data class StatusModel(val status: PredictionAccountStatusValue)

    private companion object {
        const val DEPOSIT_ADDRESS = "0xbridge0000000000000000000000000000000001"
        const val BRIDGED_USDC = "0x2791bca1f2de4661ed88a30c99a7a9449aa84174"

        val POLYGON_USDC = PolymarketBridgeAsset(
            chainId = PolymarketContracts.CHAIN_ID.toString(),
            chainName = "Polygon",
            tokenSymbol = "USDC",
            tokenAddress = PolymarketContracts.USDC_TOKEN_ADDRESS,
            decimals = 6,
            minCheckoutUsd = BigDecimal("2"),
        )

        fun activeStatus(depositAddress: String?) = PredictionAccountStatusValue.Active(
            source = StatusSource.ACTUAL,
            balance = BigDecimal.TEN,
            fiatRate = BigDecimal.ONE,
            depositCurrency = mockk<CryptoCurrency.Token>(relaxed = true),
            depositAddress = depositAddress,
        )
    }
}