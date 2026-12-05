package com.tangem.data.feedback

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.email.EmailSender
import com.tangem.domain.feedback.models.FeedbackEmail
import com.tangem.domain.feedback.models.NoMailAppError
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

internal class DefaultFeedbackRepositoryTest {

    private val emailSender: EmailSender = mockk()

    private val repository = DefaultFeedbackRepository(
        appLogsStore = mockk(),
        userWalletsListRepository = mockk(),
        walletManagersFacade = mockk(),
        emailSender = emailSender,
        appInfoProvider = mockk(),
        cloudBackupRepository = mockk(),
        isSocialBackupCompletedUseCase = mockk(),
        socialLoginFeatureToggles = mockk(),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(emailSender)
    }

    @Test
    fun `GIVEN sender sends the email WHEN sendEmail THEN email passed to sender and right returned`() {
        // Arrange
        every { emailSender.send(any()) } returns Unit.right()

        // Act
        val actual = repository.sendEmail(feedbackEmail = EMAIL)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        verify(exactly = 1) {
            emailSender.send(
                EmailSender.Email(
                    address = "support@tangempay.com",
                    subject = "Subject",
                    message = "Body",
                    attachment = ARCHIVE,
                ),
            )
        }
    }

    @Test
    fun `GIVEN no email app WHEN sendEmail THEN no mail app error with address and attachment`() {
        // Arrange
        every { emailSender.send(any()) } returns EmailSender.NoEmailApp.left()

        // Act
        val actual = repository.sendEmail(feedbackEmail = EMAIL)

        // Assert
        assertThat(actual).isEqualTo(NoMailAppError(address = "support@tangempay.com", attachment = ARCHIVE).left())
    }

    private companion object {
        val ARCHIVE = File("log.zip")
        val EMAIL = FeedbackEmail(address = "support@tangempay.com", subject = "Subject", message = "Body", file = ARCHIVE)
    }
}