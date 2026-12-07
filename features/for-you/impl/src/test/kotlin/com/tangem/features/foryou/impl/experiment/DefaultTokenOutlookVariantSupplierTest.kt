package com.tangem.features.foryou.impl.experiment

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.hashedStringValue
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class DefaultTokenOutlookVariantSupplierTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val abTestsManager: ABTestsManager = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val walletId = UserWalletId("01")
    private val userWallet = userWallet(walletId)
    private val otherWallet = userWallet(UserWalletId("02"))
    private val selectedWallet = MutableStateFlow<UserWallet?>(userWallet)
    private val supplier = DefaultTokenOutlookVariantSupplier(
        featureTogglesManager,
        abTestsManager,
        userWalletsListRepository,
    )

    init {
        every { userWalletsListRepository.selectedUserWallet } returns selectedWallet
        every { abTestsManager.hasFetchedVariants(any()) } returns true
    }

    @Test
    fun `GIVEN toggle on and treatment awaited WHEN isVariantB THEN true`() = runTest {
        // Arrange
        stubToggle(isEnabled = true)
        stubAssignment(value = "treatment")
        supplier.awaitAssignment()

        // Act
        val actual = supplier.isVariantB

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN toggle on and control awaited WHEN isVariantB THEN false`() = runTest {
        // Arrange
        stubToggle(isEnabled = true)
        stubAssignment(value = "control")
        supplier.awaitAssignment()

        // Act
        val actual = supplier.isVariantB

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN nothing awaited yet WHEN isVariantB THEN false without reading the device cache`() {
        // Arrange
        stubToggle(isEnabled = true)

        // Act
        val actual = supplier.isVariantB

        // Assert
        assertThat(actual).isFalse()
        verify(exactly = 0) { abTestsManager.getCachedValue(any()) }
        verify(exactly = 0) { abTestsManager.peekValue(any()) }
    }

    @Test
    fun `GIVEN treatment awaited WHEN next await falls back to control THEN the stale treatment is dropped`() =
        runTest {
            // Arrange
            stubToggle(isEnabled = true)
            stubAssignment(value = "treatment")
            supplier.awaitAssignment()
            stubAssignment(value = "control")

            // Act
            supplier.awaitAssignment()

            // Assert
            assertThat(supplier.isVariantB).isFalse()
        }

    @Test
    fun `GIVEN treatment awaited WHEN another screen awaits the same wallet THEN the first answer is kept`() = runTest {
        // Arrange
        stubToggle(isEnabled = true)
        stubAssignment(value = "treatment")
        supplier.awaitAssignment()
        val pendingAssignment = CompletableDeferred<String>()
        coEvery { abTestsManager.getValue(key = AMPLITUDE_KEY, defaultValue = "control") } coAnswers {
            pendingAssignment.await()
        }

        // Act
        val awaiting = launch { supplier.awaitAssignment() }
        runCurrent()
        val duringAwait = supplier.isVariantB
        pendingAssignment.complete("treatment")
        awaiting.join()

        // Assert
        assertThat(duringAwait).isTrue()
        assertThat(supplier.isVariantB).isTrue()
    }

    @Test
    fun `GIVEN treatment awaited WHEN toggle turned off THEN false`() = runTest {
        // Arrange
        stubToggle(isEnabled = true)
        stubAssignment(value = "treatment")
        supplier.awaitAssignment()
        stubToggle(isEnabled = false)

        // Act
        val actual = supplier.isVariantB

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN toggle off WHEN awaitAssignment THEN the experiment is not touched`() = runTest {
        // Arrange
        stubToggle(isEnabled = false)

        // Act
        supplier.awaitAssignment()

        // Assert
        coVerify(exactly = 0) { abTestsManager.getValue(any(), any(), any()) }
        assertThat(supplier.isVariantB).isFalse()
    }

    @Test
    fun `GIVEN variants of the selected wallet never arrive WHEN awaitAssignment THEN control without exposure`() =
        runTest {
            // Arrange
            stubToggle(isEnabled = true)
            stubAssignment(value = "treatment")
            every { abTestsManager.hasFetchedVariants(walletId.hashedStringValue) } returns false

            // Act
            supplier.awaitAssignment()

            // Assert
            assertThat(supplier.isVariantB).isFalse()
            coVerify(exactly = 0) { abTestsManager.getValue(any(), any(), any()) }
        }

    @Test
    fun `GIVEN variants of the selected wallet arrive late WHEN awaitAssignment THEN the assignment is read`() =
        runTest {
            // Arrange
            stubToggle(isEnabled = true)
            stubAssignment(value = "treatment")
            var fetched = false
            every { abTestsManager.hasFetchedVariants(walletId.hashedStringValue) } answers { fetched }

            // Act
            val awaiting = launch { supplier.awaitAssignment() }
            runCurrent()
            fetched = true
            awaiting.join()

            // Assert
            assertThat(supplier.isVariantB).isTrue()
        }

    @Test
    fun `GIVEN no selected wallet WHEN awaitAssignment THEN control without exposure`() = runTest {
        // Arrange
        stubToggle(isEnabled = true)
        stubAssignment(value = "treatment")
        selectedWallet.value = null

        // Act
        supplier.awaitAssignment()

        // Assert
        assertThat(supplier.isVariantB).isFalse()
        coVerify(exactly = 0) { abTestsManager.getValue(any(), any(), any()) }
    }

    @Test
    fun `GIVEN treatment awaited for one wallet WHEN another wallet is selected THEN false`() = runTest {
        // Arrange
        stubToggle(isEnabled = true)
        stubAssignment(value = "treatment")
        supplier.awaitAssignment()

        // Act
        selectedWallet.value = otherWallet

        // Assert
        assertThat(supplier.isVariantB).isFalse()
    }

    @Test
    fun `GIVEN wallet switched while variants are awaited WHEN awaitAssignment THEN control without exposure`() =
        runTest {
            // Arrange
            stubToggle(isEnabled = true)
            stubAssignment(value = "treatment")
            var fetched = false
            every { abTestsManager.hasFetchedVariants(walletId.hashedStringValue) } answers { fetched }

            // Act
            val awaiting = launch { supplier.awaitAssignment() }
            runCurrent()
            selectedWallet.value = otherWallet
            fetched = true
            awaiting.join()

            // Assert
            assertThat(supplier.isVariantB).isFalse()
            coVerify(exactly = 0) { abTestsManager.getValue(any(), any(), any()) }
        }

    private fun userWallet(id: UserWalletId): UserWallet = mockk { every { walletId } returns id }

    private fun stubAssignment(value: String) {
        coEvery { abTestsManager.getValue(key = AMPLITUDE_KEY, defaultValue = "control") } returns value
    }

    private fun stubToggle(isEnabled: Boolean) {
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19865_TOKEN_OUTLOOK_AB_TEST_ENABLED)
        } returns isEnabled
    }

    private companion object {
        const val AMPLITUDE_KEY = "twi_1702_token_outlook_price_block"
    }
}