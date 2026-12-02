package com.tangem.features.feed.components.v2.blocks.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.features.feed.components.v2.createTestingCoroutineDispatcherProvider
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionsBlockModelTest {

    private val predictionsAvailability: PredictionsAvailability = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val polymarketOnboardedStore: PolymarketOnboardedStore = mockk()

    private val userWallets = MutableStateFlow<List<UserWallet>?>(null)
    private val onboardedByWallet = mutableMapOf<UserWalletId, MutableStateFlow<Boolean>>()

    @BeforeEach
    fun setUp() {
        clearMocks(predictionsAvailability, userWalletsListRepository, polymarketOnboardedStore)
        userWallets.value = null
        onboardedByWallet.clear()
        every { userWalletsListRepository.userWallets } returns userWallets
        every { polymarketOnboardedStore.isOnboarded(any()) } answers {
            onboardedByWallet.getOrPut(firstArg()) { MutableStateFlow(false) }
        }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN experiment and account presence WHEN created THEN block is shown if either holds`(
        model: VisibilityModel,
    ) = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns model.isExperimentOn
        userWallets.value = listOf(wallet(id = WALLET_ID))
        onboarded(WALLET_ID).value = model.hasAccount

        // Act
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isEqualTo(model.expectedVisible)
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN experiment off and the onboarded wallet is locked WHEN created THEN block is hidden`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns false
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = true))
        onboarded(WALLET_ID).value = true

        // Act
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isFalse()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN experiment off and the onboarded wallet is single-currency WHEN created THEN block is hidden`() =
        runTest {
            // Arrange
            coEvery { predictionsAvailability.isAvailable() } returns false
            userWallets.value = listOf(wallet(id = WALLET_ID, multiCurrency = false))
            onboarded(WALLET_ID).value = true

            // Act
            val blockModel = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(blockModel.isVisible.value).isFalse()
            blockModel.onDestroy()
        }

    @ParameterizedTest
    @MethodSource("provideNoEligibleWallets")
    fun `GIVEN experiment on and no eligible wallet WHEN created THEN block is hidden`(
        wallets: List<UserWallet>?,
    ) = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns true
        userWallets.value = wallets

        // Act
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isFalse()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN experiment on and a locked wallet WHEN it is unlocked THEN block appears`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns true
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = true))
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = false))
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isTrue()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN an account and a shown block WHEN its wallet is locked THEN block hides`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns false
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = false))
        onboarded(WALLET_ID).value = true
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = true))
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isFalse()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN experiment off and wallets not loaded WHEN created THEN block is hidden`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns false

        // Act
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isFalse()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN experiment off and another eligible wallet has an account WHEN created THEN block is shown`() =
        runTest {
            // Arrange
            coEvery { predictionsAvailability.isAvailable() } returns false
            userWallets.value = listOf(wallet(id = WALLET_ID), wallet(id = OTHER_WALLET_ID))
            onboarded(OTHER_WALLET_ID).value = true

            // Act
            val blockModel = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(blockModel.isVisible.value).isTrue()
            blockModel.onDestroy()
        }

    @Test
    fun `GIVEN experiment off WHEN an account is created THEN block appears without a refresh`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns false
        userWallets.value = listOf(wallet(id = WALLET_ID))
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        onboarded(WALLET_ID).value = true
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isTrue()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN experiment off and a shown block WHEN the account is cleared THEN block hides`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns false
        userWallets.value = listOf(wallet(id = WALLET_ID))
        onboarded(WALLET_ID).value = true
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        onboarded(WALLET_ID).value = false
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isFalse()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN experiment off WHEN a wallet with an account is added THEN block appears without a refresh`() =
        runTest {
            // Arrange
            coEvery { predictionsAvailability.isAvailable() } returns false
            userWallets.value = listOf(wallet(id = WALLET_ID))
            onboarded(OTHER_WALLET_ID).value = true
            val blockModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            userWallets.value = listOf(wallet(id = WALLET_ID), wallet(id = OTHER_WALLET_ID))
            advanceUntilIdle()

            // Assert
            assertThat(blockModel.isVisible.value).isTrue()
            blockModel.onDestroy()
        }

    @Test
    fun `GIVEN experiment off and a shown block WHEN the wallet with an account is removed THEN block hides`() =
        runTest {
            // Arrange
            coEvery { predictionsAvailability.isAvailable() } returns false
            userWallets.value = listOf(wallet(id = WALLET_ID), wallet(id = OTHER_WALLET_ID))
            onboarded(OTHER_WALLET_ID).value = true
            val blockModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            userWallets.value = listOf(wallet(id = WALLET_ID))
            advanceUntilIdle()

            // Assert
            assertThat(blockModel.isVisible.value).isFalse()
            blockModel.onDestroy()
        }

    @Test
    fun `GIVEN unavailable at creation WHEN refreshed after becoming available THEN block becomes visible`() =
        runTest {
            // Arrange
            coEvery { predictionsAvailability.isAvailable() } returnsMany listOf(false, true)
            userWallets.value = listOf(wallet(id = WALLET_ID))
            val blockModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            blockModel.refreshVisibility()
            advanceUntilIdle()

            // Assert
            assertThat(blockModel.isVisible.value).isTrue()
            blockModel.onDestroy()
        }

    @Test
    fun `GIVEN no account and experiment turning off WHEN refreshed THEN block hides`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returnsMany listOf(true, false)
        userWallets.value = listOf(wallet(id = WALLET_ID))
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        blockModel.refreshVisibility()
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isFalse()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN an account and experiment turning off WHEN refreshed THEN block stays visible`() = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returnsMany listOf(true, false)
        userWallets.value = listOf(wallet(id = WALLET_ID))
        onboarded(WALLET_ID).value = true
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        blockModel.refreshVisibility()
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isTrue()
        blockModel.onDestroy()
    }

    internal data class VisibilityModel(
        val isExperimentOn: Boolean,
        val hasAccount: Boolean,
        val expectedVisible: Boolean,
    )

    private fun provideTestModels() = listOf(
        VisibilityModel(isExperimentOn = true, hasAccount = true, expectedVisible = true),
        VisibilityModel(isExperimentOn = true, hasAccount = false, expectedVisible = true),
        VisibilityModel(isExperimentOn = false, hasAccount = true, expectedVisible = true),
        VisibilityModel(isExperimentOn = false, hasAccount = false, expectedVisible = false),
    )

    private fun provideNoEligibleWallets() = listOf(
        null,
        emptyList(),
        listOf(wallet(id = WALLET_ID, locked = true)),
        listOf(wallet(id = WALLET_ID, multiCurrency = false)),
    )

    private fun onboarded(walletId: UserWalletId): MutableStateFlow<Boolean> =
        onboardedByWallet.getOrPut(walletId) { MutableStateFlow(false) }

    private fun wallet(id: UserWalletId, locked: Boolean = false, multiCurrency: Boolean = true): UserWallet =
        mockk<UserWallet.Cold> {
            every { walletId } returns id
            every { isLocked } returns locked
            every { isMultiCurrency } returns multiCurrency
        }

    private fun createModel(testScope: TestScope): PredictionsBlockModel = PredictionsBlockModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        predictionsAvailability = predictionsAvailability,
        userWalletsListRepository = userWalletsListRepository,
        getPolymarketEligibleWallets = GetPolymarketEligibleWalletsUseCase(userWalletsListRepository),
        polymarketOnboardedStore = polymarketOnboardedStore,
    )

    private companion object {
        val WALLET_ID = UserWalletId("011")
        val OTHER_WALLET_ID = UserWalletId("022")
    }
}