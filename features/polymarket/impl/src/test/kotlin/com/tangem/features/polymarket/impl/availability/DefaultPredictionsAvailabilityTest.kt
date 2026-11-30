package com.tangem.features.polymarket.impl.availability

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.hashedStringValue
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultPredictionsAvailabilityTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN experiment variant WHEN availability checked THEN only on is available`(model: VariantModel) =
        runTest {
            // Arrange
            val abTestsManager: ABTestsManager = mockk()
            coEvery { abTestsManager.getValue(key = "twi_1576_polymarket", defaultValue = "off") } returns
                model.variant
            val availability = DefaultPredictionsAvailability(
                abTestsManager = abTestsManager,
                userWalletsListRepository = repositoryWith(wallet = null),
            )

            // Act
            val actual = availability.isAvailable()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
            coVerify(exactly = 1) { abTestsManager.getValue(key = "twi_1576_polymarket", defaultValue = "off") }
        }

    @Test
    fun `GIVEN variants fetched WHEN checked for wallet THEN read without waiting`() = runTest {
        // Arrange
        val abTestsManager = abTestsManager(variant = "on")
        every { abTestsManager.hasFetchedVariants(WALLET_HASH) } returns true
        val availability = DefaultPredictionsAvailability(abTestsManager, repositoryWith(wallet()))

        // Act
        val actual = availability.isAvailableForSelectedWallet()

        // Assert
        assertThat(actual).isTrue()
        assertThat(currentTime).isEqualTo(0L)
    }

    @Test
    fun `GIVEN variants fetched after one second WHEN checked for wallet THEN waits then reads on`() = runTest {
        // Arrange
        var fetched = false
        val abTestsManager = abTestsManager(variant = "on")
        every { abTestsManager.hasFetchedVariants(WALLET_HASH) } answers { fetched }
        val availability = DefaultPredictionsAvailability(abTestsManager, repositoryWith(wallet()))

        // Act
        val actual = async { availability.isAvailableForSelectedWallet() }
        advanceTimeBy(1_000)
        runCurrent()
        coVerify(exactly = 0) { abTestsManager.getValue(any(), any<String>()) }
        fetched = true
        advanceTimeBy(200)
        runCurrent()

        // Assert
        assertThat(actual.await()).isTrue()
        coVerify(exactly = 1) { abTestsManager.getValue(key = "twi_1576_polymarket", defaultValue = "off") }
    }

    @Test
    fun `GIVEN variants never fetched WHEN checked for selected wallet THEN unavailable after timeout`() =
        runTest {
            // Arrange
            val abTestsManager = abTestsManager(variant = "on")
            every { abTestsManager.hasFetchedVariants(WALLET_HASH) } returns false
            val availability = DefaultPredictionsAvailability(abTestsManager, repositoryWith(wallet()))

            // Act
            val actual = availability.isAvailableForSelectedWallet()

            // Assert
            assertThat(actual).isFalse()
            assertThat(currentTime).isEqualTo(5_000L)
            coVerify(exactly = 0) { abTestsManager.getValue(any(), any()) }
        }

    @Test
    fun `GIVEN no selected wallet WHEN checked for selected wallet THEN variants are not awaited`() = runTest {
        // Arrange
        val abTestsManager = abTestsManager(variant = "on")
        val availability = DefaultPredictionsAvailability(abTestsManager, repositoryWith(wallet = null))

        // Act
        val actual = availability.isAvailableForSelectedWallet()

        // Assert
        assertThat(actual).isTrue()
        verify(exactly = 0) { abTestsManager.hasFetchedVariants(any()) }
    }

    @Test
    fun `GIVEN wallet variants not fetched WHEN availability checked THEN cached variant read at once`() =
        runTest {
            // Arrange
            val abTestsManager = abTestsManager(variant = "on")
            every { abTestsManager.hasFetchedVariants(WALLET_HASH) } returns false
            val availability = DefaultPredictionsAvailability(abTestsManager, repositoryWith(wallet()))

            // Act
            val actual = availability.isAvailable()

            // Assert
            assertThat(actual).isTrue()
            assertThat(currentTime).isEqualTo(0L)
            verify(exactly = 0) { abTestsManager.hasFetchedVariants(any()) }
        }

    private fun abTestsManager(variant: String): ABTestsManager = mockk {
        coEvery { getValue(key = "twi_1576_polymarket", defaultValue = "off") } returns variant
    }

    private fun wallet(): UserWallet = mockk { every { walletId } returns WALLET_ID }

    private fun repositoryWith(wallet: UserWallet?): UserWalletsListRepository = mockk {
        coEvery { selectedUserWalletSync() } returns wallet
    }

    internal data class VariantModel(val variant: String, val expected: Boolean)

    private fun provideTestModels() = listOf(
        VariantModel(variant = "on", expected = true),
        VariantModel(variant = "off", expected = false),
        VariantModel(variant = "control", expected = false),
        VariantModel(variant = "ON", expected = false),
    )

    private companion object {
        val WALLET_ID = UserWalletId("0123456789abcdef")
        val WALLET_HASH = WALLET_ID.hashedStringValue
    }
}