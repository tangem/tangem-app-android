package com.tangem.domain.polymarket.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.getEmittedValues
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ObservePredictionsFeedAvailabilityUseCaseTest {

    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val polymarketOnboardedStore: PolymarketOnboardedStore = mockk()

    private val useCase = ObservePredictionsFeedAvailabilityUseCase(
        userWalletsListRepository = userWalletsListRepository,
        getPolymarketEligibleWallets = GetPolymarketEligibleWalletsUseCase(userWalletsListRepository),
        polymarketOnboardedStore = polymarketOnboardedStore,
    )

    private val userWallets = MutableStateFlow<List<UserWallet>?>(null)
    private val onboardedByWallet = mutableMapOf<UserWalletId, MutableStateFlow<Boolean>>()

    @BeforeEach
    fun setUp() {
        clearMocks(userWalletsListRepository, polymarketOnboardedStore)
        userWallets.value = null
        onboardedByWallet.clear()
        every { userWalletsListRepository.userWallets } returns userWallets
        every { polymarketOnboardedStore.isOnboarded(any()) } answers { onboarded(firstArg()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN experiment and account presence WHEN observed THEN available if either holds`(
        model: AvailabilityModel,
    ) = runTest {
        // Arrange
        userWallets.value = listOf(wallet(id = WALLET_ID))
        onboarded(WALLET_ID).value = model.hasAccount

        // Act
        val emissions = observe(isExperimentOn = model.isExperimentOn)

        // Assert
        assertThat(emissions).containsExactly(model.expectedAvailable)
    }

    @Test
    fun `GIVEN experiment off and the onboarded wallet is locked WHEN observed THEN unavailable`() = runTest {
        // Arrange
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = true))
        onboarded(WALLET_ID).value = true

        // Act
        val emissions = observe(isExperimentOn = false)

        // Assert
        assertThat(emissions).containsExactly(false)
    }

    @Test
    fun `GIVEN experiment off and the onboarded wallet is single-currency WHEN observed THEN unavailable`() =
        runTest {
            // Arrange
            userWallets.value = listOf(wallet(id = WALLET_ID, multiCurrency = false))
            onboarded(WALLET_ID).value = true

            // Act
            val emissions = observe(isExperimentOn = false)

            // Assert
            assertThat(emissions).containsExactly(false)
        }

    @ParameterizedTest
    @MethodSource("provideNoEligibleWallets")
    fun `GIVEN experiment on and no eligible wallet WHEN observed THEN unavailable`(
        wallets: List<UserWallet>?,
    ) = runTest {
        // Arrange
        userWallets.value = wallets

        // Act
        val emissions = observe(isExperimentOn = true)

        // Assert
        assertThat(emissions).containsExactly(false)
    }

    @Test
    fun `GIVEN experiment on and a locked wallet WHEN it is unlocked THEN becomes available`() = runTest {
        // Arrange
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = true))
        val emissions = observe(isExperimentOn = true)

        // Act
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = false))

        // Assert
        assertThat(emissions).containsExactly(false, true).inOrder()
    }

    @Test
    fun `GIVEN an account and availability WHEN its wallet is locked THEN becomes unavailable`() = runTest {
        // Arrange
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = false))
        onboarded(WALLET_ID).value = true
        val emissions = observe(isExperimentOn = false)

        // Act
        userWallets.value = listOf(wallet(id = WALLET_ID, locked = true))

        // Assert
        assertThat(emissions).containsExactly(true, false).inOrder()
    }

    @Test
    fun `GIVEN experiment off and wallets not loaded WHEN observed THEN unavailable`() = runTest {
        // Arrange
        userWallets.value = null

        // Act
        val emissions = observe(isExperimentOn = false)

        // Assert
        assertThat(emissions).containsExactly(false)
    }

    @Test
    fun `GIVEN experiment off and another eligible wallet has an account WHEN observed THEN available`() = runTest {
        // Arrange
        userWallets.value = listOf(wallet(id = WALLET_ID), wallet(id = OTHER_WALLET_ID))
        onboarded(OTHER_WALLET_ID).value = true

        // Act
        val emissions = observe(isExperimentOn = false)

        // Assert
        assertThat(emissions).containsExactly(true)
    }

    @Test
    fun `GIVEN experiment off WHEN an account is created THEN becomes available`() = runTest {
        // Arrange
        userWallets.value = listOf(wallet(id = WALLET_ID))
        val emissions = observe(isExperimentOn = false)

        // Act
        onboarded(WALLET_ID).value = true

        // Assert
        assertThat(emissions).containsExactly(false, true).inOrder()
    }

    @Test
    fun `GIVEN experiment off and availability WHEN the account is cleared THEN becomes unavailable`() = runTest {
        // Arrange
        userWallets.value = listOf(wallet(id = WALLET_ID))
        onboarded(WALLET_ID).value = true
        val emissions = observe(isExperimentOn = false)

        // Act
        onboarded(WALLET_ID).value = false

        // Assert
        assertThat(emissions).containsExactly(true, false).inOrder()
    }

    @Test
    fun `GIVEN experiment off WHEN a wallet with an account is added THEN becomes available`() = runTest {
        // Arrange
        userWallets.value = listOf(wallet(id = WALLET_ID))
        onboarded(OTHER_WALLET_ID).value = true
        val emissions = observe(isExperimentOn = false)

        // Act
        userWallets.value = listOf(wallet(id = WALLET_ID), wallet(id = OTHER_WALLET_ID))

        // Assert
        assertThat(emissions).containsExactly(false, true).inOrder()
    }

    @Test
    fun `GIVEN experiment off and availability WHEN the wallet with an account is removed THEN becomes unavailable`() =
        runTest {
            // Arrange
            userWallets.value = listOf(wallet(id = WALLET_ID), wallet(id = OTHER_WALLET_ID))
            onboarded(OTHER_WALLET_ID).value = true
            val emissions = observe(isExperimentOn = false)

            // Act
            userWallets.value = listOf(wallet(id = WALLET_ID))

            // Assert
            assertThat(emissions).containsExactly(true, false).inOrder()
        }

    @Test
    fun `GIVEN experiment on and eligible wallets WHEN observed THEN the onboarded store is never queried`() =
        runTest {
            // Arrange
            userWallets.value = listOf(wallet(id = WALLET_ID), wallet(id = OTHER_WALLET_ID))

            // Act
            val emissions = observe(isExperimentOn = true)

            // Assert
            assertThat(emissions).containsExactly(true)
            verify(exactly = 0) { polymarketOnboardedStore.isOnboarded(any()) }
        }

    internal data class AvailabilityModel(
        val isExperimentOn: Boolean,
        val hasAccount: Boolean,
        val expectedAvailable: Boolean,
    )

    private fun provideTestModels() = listOf(
        AvailabilityModel(isExperimentOn = true, hasAccount = true, expectedAvailable = true),
        AvailabilityModel(isExperimentOn = true, hasAccount = false, expectedAvailable = true),
        AvailabilityModel(isExperimentOn = false, hasAccount = true, expectedAvailable = true),
        AvailabilityModel(isExperimentOn = false, hasAccount = false, expectedAvailable = false),
    )

    private fun provideNoEligibleWallets() = listOf(
        null,
        emptyList(),
        listOf(wallet(id = WALLET_ID, locked = true)),
        listOf(wallet(id = WALLET_ID, multiCurrency = false)),
    )

    private fun TestScope.observe(isExperimentOn: Boolean): List<Boolean> = getEmittedValues(useCase(isExperimentOn))

    private fun onboarded(walletId: UserWalletId): MutableStateFlow<Boolean> =
        onboardedByWallet.getOrPut(walletId) { MutableStateFlow(false) }

    private fun wallet(id: UserWalletId, locked: Boolean = false, multiCurrency: Boolean = true): UserWallet =
        mockk<UserWallet.Cold> {
            every { walletId } returns id
            every { isLocked } returns locked
            every { isMultiCurrency } returns multiCurrency
        }

    private companion object {
        val WALLET_ID = UserWalletId("011")
        val OTHER_WALLET_ID = UserWalletId("022")
    }
}