package com.tangem.domain.feedback

import android.content.res.Resources
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.feedback.models.FeedbackEmail
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.PhoneInfo
import com.tangem.domain.feedback.models.UserWalletsInfo
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.feedback.repository.FeedbackRepository
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.TangemPayTxHistoryItem
import com.tangem.test.core.ProvideTestModels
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
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.File

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SendFeedbackEmailUseCaseTest {

    private val feedbackRepository: FeedbackRepository = mockk(relaxUnitFun = true)
    private val featureToggles: FeedbackFeatureToggles = mockk()
    private val resources: Resources = mockk {
        every { getString(any()) } returns PREFACE
    }

    private val useCase = SendFeedbackEmailUseCase(
        feedbackRepository = feedbackRepository,
        resources = resources,
        featureToggles = featureToggles,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(feedbackRepository, featureToggles)
        every { featureToggles.isPaySupportAddressChipEnabled } returns true
        every { feedbackRepository.sendEmail(any()) } returns Unit.right()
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
                        address = "support@tangem.com",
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
        every { feedbackRepository.sendEmail(capture(email)) } returns Unit.right()

        // Act
        useCase(type = featureIsBeta())

        // Assert
        assertThat(email.captured).isEqualTo(
            FeedbackEmail(
                address = "support@tangem.com",
                subject = "[Visa] General help",
                message = "$PREFACE\n\n$EXPECTED_BODY",
                file = null,
            ),
        )
        coVerify(exactly = 0) { feedbackRepository.getZipLogFile(any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("providePayAddressModels")
    fun `GIVEN Pay email type WHEN invoke without Pay support context THEN email goes to its production mailbox`(
        model: PayAddressModel,
    ) = runTest {
        // Arrange
        val email = slot<FeedbackEmail>()
        every { feedbackRepository.sendEmail(capture(email)) } returns Unit.right()
        every { feedbackRepository.getUserWalletsInfo(any()) } returns UserWalletsInfo(
            selectedUserWalletId = USER_WALLET_ID.stringValue,
            totalUserWallets = 1,
        )
        coEvery { feedbackRepository.getBlockchainInfoList(any()) } returns emptyList()
        every { feedbackRepository.getBlockchainErrorInfo(any()) } returns null

        // Act
        useCase(type = model.type)

        // Assert
        assertThat(email.captured.address).isEqualTo(model.expectedAddress)
    }

    @Test
    fun `GIVEN flag on and pay context WHEN no mail app THEN no mail app error returned`() = runTest {
        // Arrange
        coEvery { feedbackRepository.getZipLogFile(infoLogs = any(), includeAppLog = false) } returns ARCHIVE
        every { feedbackRepository.sendEmail(any()) } returns NO_MAIL_APP_ERROR.left()

        // Act
        val actual = useCase(type = featureIsBeta(), paySupportContext = cardScreenMenuContext())

        // Assert
        assertThat(actual).isEqualTo(NO_MAIL_APP_ERROR.left())
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN flag off or no pay context WHEN no mail app THEN right returned`(model: NoErrorModel) = runTest {
        // Arrange
        every { featureToggles.isPaySupportAddressChipEnabled } returns model.isFlagEnabled
        coEvery { feedbackRepository.getZipLogFile(infoLogs = any(), includeAppLog = false) } returns ARCHIVE
        every { feedbackRepository.sendEmail(any()) } returns NO_MAIL_APP_ERROR.left()

        // Act
        val actual = useCase(type = featureIsBeta(), paySupportContext = model.paySupportContext)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    private fun provideTestModels() = listOf(
        NoErrorModel(isFlagEnabled = false, paySupportContext = cardScreenMenuContext()),
        NoErrorModel(isFlagEnabled = true, paySupportContext = null),
    )

    data class NoErrorModel(val isFlagEnabled: Boolean, val paySupportContext: PaySupportContext?)

    private fun providePayAddressModels(): List<PayAddressModel> {
        val wallet = WalletMetaInfo(userWalletId = USER_WALLET_ID)
        val disputedTx = mockk<TangemPayTxHistoryItem> { every { jsonRepresentation } returns "{}" }
        return listOf(
            PayAddressModel(
                type = FeedbackEmailType.TangemPay.DirectUserRequest(wallet, CUSTOMER_ID),
                expectedAddress = "support@tangem.com",
            ),
            PayAddressModel(
                type = FeedbackEmailType.TangemPay.MoneyAccountRequest(wallet, CUSTOMER_ID, MoneyAccountCurrency.USD),
                expectedAddress = "support@tangem.com",
            ),
            PayAddressModel(
                type = FeedbackEmailType.TangemPay.FailedIssueCard(wallet, CUSTOMER_ID),
                expectedAddress = "support@tangem.com",
            ),
            PayAddressModel(
                type = FeedbackEmailType.TangemPay.Dispute(disputedTx, wallet, CUSTOMER_ID),
                expectedAddress = "support@tangem.com",
            ),
            PayAddressModel(
                type = FeedbackEmailType.TangemPay.Withdrawal(wallet, CUSTOMER_ID, providerName = "P", txId = "tx"),
                expectedAddress = "support@tangem.com",
            ),
            PayAddressModel(
                type = FeedbackEmailType.TangemPay.FeatureIsBeta(wallet, CUSTOMER_ID),
                expectedAddress = "support@tangem.com",
            ),
            PayAddressModel(
                type = FeedbackEmailType.TangemPay.FeatureIsBeta(wallet.copy(isStart2Coin = true), CUSTOMER_ID),
                expectedAddress = "support@tangem.com",
            ),
            PayAddressModel(
                type = FeedbackEmailType.TangemPay.KycRejected(wallet, CUSTOMER_ID),
                expectedAddress = "support@paera.com",
            ),
        )
    }

    data class PayAddressModel(val type: FeedbackEmailType.TangemPay, val expectedAddress: String)

    private fun cardScreenMenuContext() = PaySupportContext(
        source = PaySupportSource.CARD_SCREEN_MENU,
        customerId = CUSTOMER_ID,
        details = emptyList(),
    )

    private fun featureIsBeta() = FeedbackEmailType.TangemPay.FeatureIsBeta(
        walletMetaInfo = WalletMetaInfo(userWalletId = null),
        customerId = CUSTOMER_ID,
    )

    private companion object {
        const val PREFACE = "Preface"
        const val CUSTOMER_ID = "customer-1"
        val USER_WALLET_ID = UserWalletId("011")
        val ARCHIVE = File("log.zip")
        val NO_MAIL_APP_ERROR = NoMailAppError(address = "support@tangempay.com", attachment = ARCHIVE)
        val EXPECTED_BODY = """
            Phone model: Pixel 7 Pro
            OS version: 15
            App version: 6.11
            ----------
            Tangem Pay Customer ID: customer-1
        """.trimIndent()
    }
}