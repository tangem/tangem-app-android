package com.tangem.features.details.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.details.impl.R
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class DetailsModelConnectionsTest : DetailsModelTestBase() {

    @Test
    fun `GIVEN all wallets locked WHEN init THEN connections row is disabled`() = runTest {
        // Arrange
        wallets.value = listOf(wallet(isLocked = true), wallet(isLocked = true))

        // Act
        createModel(this).also { advanceUntilIdle() }.onDestroy()

        // Assert
        verify(exactly = 1) { itemsBuilder.updateConnectionsAvailability(any(), true, any()) }
    }

    @Test
    fun `GIVEN an unlocked wallet WHEN init THEN connections row is enabled`() = runTest {
        // Arrange
        wallets.value = listOf(wallet(isLocked = true), wallet(isLocked = false))

        // Act
        createModel(this).also { advanceUntilIdle() }.onDestroy()

        // Assert
        verify(exactly = 1) { itemsBuilder.updateConnectionsAvailability(any(), false, any()) }
        verify(exactly = 0) { itemsBuilder.updateConnectionsAvailability(any(), true, any()) }
    }

    @Test
    fun `GIVEN all wallets locked WHEN one is unlocked THEN connections row is enabled again`() = runTest {
        // Arrange
        wallets.value = listOf(wallet(isLocked = true))
        val model = createModel(this).also { advanceUntilIdle() }

        // Act
        wallets.value = listOf(wallet(isLocked = false))
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { itemsBuilder.updateConnectionsAvailability(any(), true, any()) }
        verify(exactly = 1) { itemsBuilder.updateConnectionsAvailability(any(), false, any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN disabled connections row WHEN tapped THEN unlock toast is shown`() = runTest {
        // Arrange
        wallets.value = listOf(wallet(isLocked = true))
        val model = createModel(this).also { advanceUntilIdle() }

        // Act
        onDisabledConnectionsClickSlot.captured()

        // Assert
        val expected = TangemToastMessage(label = resourceReference(R.string.wc_connections_unlock_wallets_toast))
        verify(exactly = 1) { uiMessageSender.send(expected) }
        assertThat(onDisabledConnectionsClickSlot.isCaptured).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN only single-currency wallets unlocked WHEN init THEN connections row is disabled`() = runTest {
        // Arrange
        wallets.value = listOf(singleCurrencyWallet(isLocked = false), wallet(isLocked = true))

        // Act
        createModel(this).also { advanceUntilIdle() }.onDestroy()

        // Assert
        verify(exactly = 1) { itemsBuilder.updateConnectionsAvailability(any(), true, any()) }
        verify(exactly = 0) { itemsBuilder.updateConnectionsAvailability(any(), false, any()) }
    }

    @Test
    fun `GIVEN no multi-currency wallets WHEN disabled row tapped THEN no toast is shown`() = runTest {
        // Arrange
        wallets.value = listOf(singleCurrencyWallet(isLocked = false), singleCurrencyWallet(isLocked = true))
        val model = createModel(this).also { advanceUntilIdle() }

        // Act
        onDisabledConnectionsClickSlot.captured()

        // Assert
        verify(exactly = 1) { itemsBuilder.updateConnectionsAvailability(any(), true, any()) }
        verify(exactly = 0) { uiMessageSender.send(any()) }
        model.onDestroy()
    }

    private fun wallet(isLocked: Boolean): UserWallet = mockk<UserWallet.Hot> {
        every { this@mockk.isLocked } returns isLocked
    }

    private fun singleCurrencyWallet(isLocked: Boolean): UserWallet = mockk<UserWallet.Cold> {
        every { this@mockk.isLocked } returns isLocked
        every { isMultiCurrency } returns false
    }
}