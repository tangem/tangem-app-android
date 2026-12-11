package com.tangem.tap.routing

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.analytics.models.ExceptionAnalyticsEvent
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultNavigationFailureHandlerTest {

    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val analyticsExceptionHandler: AnalyticsExceptionHandler = mockk(relaxed = true)

    private val handler = DefaultNavigationFailureHandler(uiMessageSender, analyticsExceptionHandler)

    @BeforeEach
    fun resetMocks() {
        clearMocks(uiMessageSender, analyticsExceptionHandler)
    }

    @Test
    fun `GIVEN navigation failure WHEN handled THEN failure is sent to analytics and shown to the user`() {
        // Arrange
        val message = slot<UiMessage>()

        // Act
        handler.onNavigationFailed("Unable to push Wallet")

        // Assert
        verify(exactly = 1) { analyticsExceptionHandler.sendException(any<ExceptionAnalyticsEvent>()) }
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        val snackbar = message.captured as SnackbarMessage
        assertThat(snackbar.copy(action = null)).isEqualTo(
            SnackbarMessage(
                message = resourceReference(R.string.common_unknown_error),
                duration = SnackbarMessage.Duration.Indefinite,
                onDismissRequest = snackbar.onDismissRequest,
                actionLabel = resourceReference(R.string.common_ok),
            ),
        )
        assertThat(snackbar.action).isNotNull()
    }
}