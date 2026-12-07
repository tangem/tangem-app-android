package com.tangem.features.welcome.impl.unlock

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.common.wallets.error.UnlockWalletError
import com.tangem.domain.common.wallets.error.UnlockWalletError.UnableToUnlock
import com.tangem.domain.common.wallets.error.UnlockWalletError.UnableToUnlock.Reason
import com.tangem.features.welcome.impl.R
import com.tangem.features.welcome.impl.analytics.SignInAnalyticsEvent
import com.tangem.features.welcome.unlock.handle
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class DefaultUnlockWalletErrorHandlerTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val handler = DefaultUnlockWalletErrorHandler(analyticsEventHandler)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ShowError {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an unlock error WHEN showError THEN the matching message is shown and tracked`(model: ErrorModel) {
            // Arrange
            val shown = mutableListOf<EventMessage>()

            // Act
            handler.showError(error = model.error, isFromUnlockAll = model.isFromUnlockAll, showMessage = shown::add)

            // Assert
            assertThat(shown.map(::toText)).isEqualTo(listOfNotNull(model.expectedText))
            if (model.expectedEvent != null) {
                verify(exactly = 1) { analyticsEventHandler.send(model.expectedEvent) }
            } else {
                verify(exactly = 0) { analyticsEventHandler.send(any()) }
            }
        }

        private fun provideTestModels() = listOf(
            ErrorModel(
                name = "biometrics updated while unlocking all",
                error = UnableToUnlock.WithReason(Reason.AllKeysInvalidated),
                isFromUnlockAll = true,
                expectedText = dialogText(
                    R.string.biometric_updated_warning_title,
                    R.string.biometric_updated_warning_description,
                ),
                expectedEvent = SignInAnalyticsEvent.ErrorBiometricUpdated(isFromUnlockAll = true),
            ),
            ErrorModel(
                name = "biometrics updated while unlocking one wallet",
                error = UnableToUnlock.WithReason(Reason.AllKeysInvalidated),
                isFromUnlockAll = false,
                expectedText = dialogText(
                    R.string.biometric_updated_warning_title,
                    R.string.biometric_updated_warning_description,
                ),
                expectedEvent = SignInAnalyticsEvent.ErrorBiometricUpdated(isFromUnlockAll = false),
            ),
            ErrorModel(
                name = "biometrics disabled",
                error = UnableToUnlock.WithReason(Reason.BiometricsAuthenticationDisabled),
                expectedText = dialogText(
                    R.string.biometric_disabled_warning_title,
                    R.string.biometric_disabled_warning_description,
                ),
            ),
            ErrorModel(
                name = "permanent lockout",
                error = UnableToUnlock.WithReason(Reason.BiometricsAuthenticationLockout(isPermanent = true)),
                expectedText = dialogText(
                    R.string.biometric_lockout_permanent_warning_title,
                    R.string.biometric_lockout_permanent_warning_description_2,
                ),
            ),
            ErrorModel(
                name = "temporary lockout",
                error = UnableToUnlock.WithReason(Reason.BiometricsAuthenticationLockout(isPermanent = false)),
                expectedText = dialogText(
                    R.string.biometric_lockout_warning_title,
                    R.string.biometric_lockout_warning_description_2,
                ),
            ),
            ErrorModel(
                name = "raw exception",
                error = UnableToUnlock.RawException(IllegalStateException("boom")),
                expectedText = MessageText(
                    title = resourceReference(R.string.common_something_went_wrong),
                    message = stringReference(IllegalStateException("boom").toString()),
                ),
            ),
            ErrorModel(name = "empty", error = UnableToUnlock.Empty, expectedText = null),
            ErrorModel(
                name = "wrong card",
                error = UnlockWalletError.ScannedCardWalletNotMatched,
                expectedText = toText(Dialogs.wrongWalletTapped()),
            ),
            ErrorModel(
                name = "wallet not found",
                error = UnlockWalletError.UserWalletNotFound,
                expectedText = MessageText(title = null, message = TextReference.Res(R.string.generic_error)),
            ),
            ErrorModel(name = "already unlocked", error = UnlockWalletError.AlreadyUnlocked, expectedText = null),
            ErrorModel(name = "user cancelled", error = UnlockWalletError.UserCancelled, expectedText = null),
        )
    }

    @Nested
    inner class Handle {

        @Test
        fun `GIVEN already unlocked WHEN handle THEN only the caller reaction runs`() {
            // Arrange
            val reactions = mutableListOf<String>()

            // Act
            handler.handle(
                error = UnlockWalletError.AlreadyUnlocked,
                isFromUnlockAll = false,
                onAlreadyUnlocked = { reactions += "already unlocked" },
                onUserCancelled = { reactions += "cancelled" },
                showMessage = { reactions += "message" },
            )

            // Assert
            assertThat(reactions).containsExactly("already unlocked")
        }

        @Test
        fun `GIVEN user cancelled WHEN handle THEN only the caller reaction runs`() {
            // Arrange
            val reactions = mutableListOf<String>()

            // Act
            handler.handle(
                error = UnlockWalletError.UserCancelled,
                isFromUnlockAll = false,
                onAlreadyUnlocked = { reactions += "already unlocked" },
                onUserCancelled = { reactions += "cancelled" },
                showMessage = { reactions += "message" },
            )

            // Assert
            assertThat(reactions).containsExactly("cancelled")
        }

        @Test
        fun `GIVEN biometrics updated WHEN handle THEN the message is shown and tracked`() {
            // Arrange
            val reactions = mutableListOf<String>()

            // Act
            handler.handle(
                error = UnableToUnlock.WithReason(Reason.AllKeysInvalidated),
                isFromUnlockAll = true,
                onAlreadyUnlocked = { reactions += "already unlocked" },
                onUserCancelled = { reactions += "cancelled" },
                showMessage = { reactions += "message" },
            )

            // Assert
            assertThat(reactions).containsExactly("message")
            verify(exactly = 1) {
                analyticsEventHandler.send(SignInAnalyticsEvent.ErrorBiometricUpdated(isFromUnlockAll = true))
            }
        }
    }

    internal data class ErrorModel(
        val name: String,
        val error: UnlockWalletError,
        val isFromUnlockAll: Boolean = false,
        val expectedText: MessageText?,
        val expectedEvent: AnalyticsEvent? = null,
    ) {
        override fun toString(): String = name
    }

    /** Messages carry lambdas, so tests compare only what the user reads. */
    internal data class MessageText(val title: TextReference?, val message: TextReference)

    private companion object {

        fun dialogText(title: Int, message: Int) = MessageText(
            title = resourceReference(title),
            message = resourceReference(message),
        )

        fun toText(message: EventMessage): MessageText = when (message) {
            is DialogMessage -> MessageText(title = message.title, message = message.message)
            is SnackbarMessage -> MessageText(title = null, message = message.message)
            else -> error("Unexpected message $message")
        }
    }
}