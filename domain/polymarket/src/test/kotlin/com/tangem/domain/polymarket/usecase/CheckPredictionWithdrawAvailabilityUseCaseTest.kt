package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketBridgeAsset
import com.tangem.domain.polymarket.model.PolymarketBridgeError
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CheckPredictionWithdrawAvailabilityUseCaseTest {

    private val bridgeRepository: PolymarketBridgeRepository = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()

    private val useCase = CheckPredictionWithdrawAvailabilityUseCase(
        bridgeRepository = bridgeRepository,
        deriveAddresses = deriveAddresses,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(bridgeRepository, deriveAddresses)
        coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns POLYMARKET_ADDRESSES
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN supported assets WHEN checked THEN withdraw is available only with polygon usdc listed`(
        model: AssetsModel,
    ) = runTest {
        // Arrange
        coEvery { bridgeRepository.refreshSupportedAssets() } returns model.assets

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN no stored polymarket addresses WHEN checked THEN withdraw is unavailable without asking the bridge`() =
        runTest {
            // Arrange
            coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns null
            coEvery { bridgeRepository.refreshSupportedAssets() } returns listOf(POLYGON_USDC).right()

            // Act
            val actual = useCase(userWalletId = USER_WALLET_ID)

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

    data class AssetsModel(
        val assets: Either<PolymarketBridgeError, List<PolymarketBridgeAsset>>,
        val expected: Boolean,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "011")
        const val BRIDGED_USDC = "0x2791bca1f2de4661ed88a30c99a7a9449aa84174"

        val POLYGON_USDC = PolymarketBridgeAsset(
            chainId = PolymarketContracts.CHAIN_ID.toString(),
            chainName = "Polygon",
            tokenSymbol = "USDC",
            tokenAddress = PolymarketContracts.USDC_TOKEN_ADDRESS,
            decimals = 6,
            minCheckoutUsd = BigDecimal("2"),
        )

        val POLYMARKET_ADDRESSES = PolymarketAddresses(
            ownerAddress = "0x1111111111111111111111111111111111111111",
            depositWalletAddress = "0xdeposit",
            userWalletId = USER_WALLET_ID,
        )
    }
}