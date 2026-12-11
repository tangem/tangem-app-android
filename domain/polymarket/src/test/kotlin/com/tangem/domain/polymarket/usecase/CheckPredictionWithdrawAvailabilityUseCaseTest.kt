package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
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
import org.junit.jupiter.params.provider.MethodSource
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
        val actual = useCase(
            userWalletId = USER_WALLET_ID,
            accountStatus = activeStatus(depositAddress = BRIDGE_ADDRESS),
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN an active account without a bridge deposit address WHEN checked THEN withdraw is available`() = runTest {
        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, accountStatus = activeStatus(depositAddress = null))

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN no stored deposit wallet WHEN checked THEN withdraw is unavailable without asking the bridge`() =
        runTest {
            // Arrange
            coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns null

            // Act
            val actual = useCase(userWalletId = USER_WALLET_ID, accountStatus = activeStatus(depositAddress = null))

            // Assert
            assertThat(actual).isFalse()
            coVerify(exactly = 0) { bridgeRepository.refreshSupportedAssets() }
        }

    @ParameterizedTest
    @MethodSource("provideStatusModels")
    fun `GIVEN an account not ready to trade WHEN checked THEN withdraw is unavailable without asking the bridge`(
        model: StatusModel,
    ) = runTest {
        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, accountStatus = model.status)

        // Assert
        assertThat(actual).isFalse()
        coVerify(exactly = 0) { bridgeRepository.refreshSupportedAssets() }
    }

    private fun provideTestModels() = listOf(
        AssetsModel(assets = listOf(POLYGON_USDC).right(), expected = true),
        AssetsModel(
            assets = listOf(
                POLYGON_USDC.copy(tokenAddress = PolymarketContracts.USDC_TOKEN_ADDRESS.uppercase()),
            ).right(),
            expected = true,
        ),
        AssetsModel(assets = listOf(POLYGON_USDC.copy(minCheckoutUsd = null)).right(), expected = true),
        AssetsModel(assets = listOf(POLYGON_USDC.copy(chainId = "8453", chainName = "Base")).right(), expected = false),
        AssetsModel(assets = listOf(POLYGON_USDC.copy(tokenAddress = BRIDGED_USDC)).right(), expected = false),
        AssetsModel(assets = emptyList<PolymarketBridgeAsset>().right(), expected = false),
        AssetsModel(assets = PolymarketBridgeError.Network.left(), expected = false),
    )

    private fun provideStatusModels() = listOf(
        StatusModel(status = PredictionAccountStatusValue.Loading),
        StatusModel(status = PredictionAccountStatusValue.NotOnboarded),
        StatusModel(status = PredictionAccountStatusValue.Onboarded(source = StatusSource.ACTUAL)),
        StatusModel(
            status = PredictionAccountStatusValue.Onboarding(
                source = StatusSource.ACTUAL,
                stage = PredictionAccountStatusValue.Onboarding.Stage.APPROVING,
            ),
        ),
        StatusModel(status = PredictionAccountStatusValue.Error.OnboardingFailed),
        StatusModel(status = PredictionAccountStatusValue.Error.Unavailable),
    )

    data class AssetsModel(
        val assets: Either<PolymarketBridgeError, List<PolymarketBridgeAsset>>,
        val expected: Boolean,
    )

    data class StatusModel(val status: PredictionAccountStatusValue)

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "011")
        const val BRIDGE_ADDRESS = "0xbridge0000000000000000000000000000000001"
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

        fun activeStatus(depositAddress: String?) = PredictionAccountStatusValue.Active(
            source = StatusSource.ACTUAL,
            balance = BigDecimal.TEN,
            fiatRate = BigDecimal.ONE,
            depositCurrency = mockk<CryptoCurrency.Token>(relaxed = true),
            depositAddress = depositAddress,
        )
    }
}