package com.tangem.common.ui.alerts

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class DemoModeGuardTest {

    private val userWallet: UserWallet.Cold = mockk()
    private val isDemoCardUseCase: IsDemoCardUseCase = mockk()
    private val uiMessageSender: UiMessageSender = mockk()

    private val guard = DemoModeGuard(isDemoCardUseCase = isDemoCardUseCase, uiMessageSender = uiMessageSender)

    @BeforeEach
    fun resetMocks() {
        clearMocks(isDemoCardUseCase, uiMessageSender)
        every { uiMessageSender.send(any()) } just runs
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BlockIfDemo {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wallet WHEN checked THEN dialog is shown only for a demo card`(model: DemoModel) {
            // Arrange
            every { isDemoCardUseCase(userWallet) } returns model.isDemo

            // Act
            val isBlocked = guard.blockIfDemo(userWallet)

            // Assert
            assertThat(isBlocked).isEqualTo(model.isDemo)
            verify(exactly = if (model.isDemo) 1 else 0) { uiMessageSender.send(any()) }
        }

        @Test
        fun `GIVEN demo card and dismiss callback WHEN dialog dismissed THEN demo dialog invokes the callback`() {
            // Arrange
            every { isDemoCardUseCase(userWallet) } returns true
            val dialog = slot<DialogMessage>()
            every { uiMessageSender.send(capture(dialog)) } just runs
            val onDismissRequest: () -> Unit = mockk(relaxed = true)

            // Act
            guard.blockIfDemo(userWallet = userWallet, onDismissRequest = onDismissRequest)
            dialog.captured.onDismissRequest()

            // Assert
            assertThat(dialog.captured).isEqualTo(demoModeDialogMessage(onDismissRequest = onDismissRequest))
            verify(exactly = 1) { onDismissRequest() }
        }

        private fun provideTestModels() = listOf(DemoModel(isDemo = true), DemoModel(isDemo = false))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RunUnlessDemo {

        private val onBlocked: () -> Unit = mockk(relaxed = true)
        private val action: () -> Unit = mockk(relaxed = true)

        @BeforeEach
        fun resetCallbacks() {
            clearMocks(onBlocked, action)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wallet WHEN guarded THEN demo card gets the dialog and other wallets get the action`(
            model: DemoModel,
        ) {
            // Arrange
            every { isDemoCardUseCase(userWallet) } returns model.isDemo

            // Act
            guard.runUnlessDemo(userWallet = userWallet, onBlocked = onBlocked, action = action)

            // Assert
            val demoCalls = if (model.isDemo) 1 else 0
            verify(exactly = demoCalls) { onBlocked() }
            verify(exactly = demoCalls) { uiMessageSender.send(any()) }
            verify(exactly = 1 - demoCalls) { action() }
        }

        @Test
        fun `GIVEN demo card and dismiss callback WHEN dialog dismissed THEN demo dialog invokes the callback`() {
            // Arrange
            every { isDemoCardUseCase(userWallet) } returns true
            val dialog = slot<DialogMessage>()
            every { uiMessageSender.send(capture(dialog)) } just runs
            val onDismissRequest: () -> Unit = mockk(relaxed = true)

            // Act
            guard.runUnlessDemo(userWallet = userWallet, onDismissRequest = onDismissRequest, action = action)
            dialog.captured.onDismissRequest()

            // Assert
            assertThat(dialog.captured).isEqualTo(demoModeDialogMessage(onDismissRequest = onDismissRequest))
            verify(exactly = 1) { onDismissRequest() }
        }

        private fun provideTestModels() = listOf(DemoModel(isDemo = true), DemoModel(isDemo = false))
    }

    internal data class DemoModel(val isDemo: Boolean)
}