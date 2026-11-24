package com.tangem.domain.feedback

import android.content.res.Resources
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.feedback.models.FeedbackEmail
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.PhoneInfo
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.feedback.repository.FeedbackRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

internal class SendFeedbackEmailUseCaseTest {

    private val feedbackRepository: FeedbackRepository = mockk(relaxUnitFun = true)
    private val resources: Resources = mockk {
        every { getString(any()) } returns PREFACE
    }

    private val useCase = SendFeedbackEmailUseCase(feedbackRepository = feedbackRepository, resources = resources)

    @BeforeEach
    fun setUp() {
        clearMocks(feedbackRepository)
        every { feedbackRepository.getPhoneInfo() } returns PhoneInfo(
            phoneModel = "Pixel 7 Pro",
            osVersion = "15",
            appVersion = "6.11",
        )
    }

    @Test
    fun `GIVEN a Pay support context WHEN invoke THEN email goes to its mailbox with the block and an info-only archive`() =
        runTest {
            // Arrange
            val archive = File("log.zip")
            coEvery { feedbackRepository.getZipLogFile(infoLogs = any(), includeAppLog = false) } returns archive
            val context = PaySupportContext(
                source = PaySupportSource.CARD_SCREEN_MENU,
                customerId = CUSTOMER_ID,
                details = listOf("Plan: Plus"),
            )
            val bodyWithContext = EXPECTED_BODY + "\n\n" + """
                --------
                Support context
                Customer ID: customer-1
                Source ID: card_screen_menu
                Opened from: Card screen (⋯ menu)
                Plan: Plus
            """.trimIndent()

            // Act
            useCase(type = featureIsBeta(), paySupportContext = context)

            // Assert
            verify(exactly = 1) {
                feedbackRepository.sendEmail(
                    FeedbackEmail(
                        address = "support@tangempay.com",
                        subject = "[Tangem Pay] Card",
                        message = "$PREFACE\n\n$bodyWithContext",
                        file = archive,
                    ),
                )
            }
            coVerify(exactly = 1) {
                feedbackRepository.getZipLogFile(infoLogs = bodyWithContext, includeAppLog = false)
            }
        }

    @Test
    fun `GIVEN no Pay support context WHEN invoke THEN production email without attachment`() = runTest {
        // Arrange
        val email = slot<FeedbackEmail>()
        every { feedbackRepository.sendEmail(capture(email)) } returns Unit

        // Act
        useCase(type = featureIsBeta())

        // Assert
        assertThat(email.captured).isEqualTo(
            FeedbackEmail(
                address = "pay@tangem.com",
                subject = "[Visa] General help",
                message = "$PREFACE\n\n$EXPECTED_BODY",
                file = null,
            ),
        )
        coVerify(exactly = 0) { feedbackRepository.getZipLogFile(any(), any()) }
    }

    private fun featureIsBeta() = FeedbackEmailType.TangemPay.FeatureIsBeta(
        walletMetaInfo = WalletMetaInfo(userWalletId = null),
        customerId = CUSTOMER_ID,
    )

    private companion object {
        const val PREFACE = "Preface"
        const val CUSTOMER_ID = "customer-1"
        val EXPECTED_BODY = """
            Phone model: Pixel 7 Pro
            OS version: 15
            App version: 6.11
            ----------
            Tangem Pay Customer ID: customer-1
        """.trimIndent()
    }
}