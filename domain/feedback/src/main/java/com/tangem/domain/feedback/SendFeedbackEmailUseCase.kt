package com.tangem.domain.feedback

import android.content.res.Resources
import arrow.core.Either
import arrow.core.right
import com.tangem.core.res.R
import com.tangem.core.res.getStringSafe
import com.tangem.domain.feedback.models.FeedbackEmail
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.repository.FeedbackRepository
import com.tangem.domain.feedback.utils.*
import java.io.File

private const val BINDER_MAX_SIZE_BYTES = 500_000 // Safe limit under Android's 1MB Binder limit

/**
 * Get email with feedback for support
 *
 * @property feedbackRepository feedback repository
 * @property resources          resources for getting strings
 * @property featureToggles     feedback feature toggles
 *
[REDACTED_AUTHOR]
 */
class SendFeedbackEmailUseCase(
    private val feedbackRepository: FeedbackRepository,
    private val resources: Resources,
    private val featureToggles: FeedbackFeatureToggles,
) {

    private val emailSubjectResolver = EmailSubjectResolver(resources)
    private val emailMessageTitleResolver = EmailMessageTitleResolver(resources)
    private val emailMessageBodyResolver = EmailMessageBodyResolver(feedbackRepository)

    /** Returns [NoMailAppError] only for an email with [paySupportContext] that no installed app can send */
    suspend operator fun invoke(
        type: FeedbackEmailType,
        paySupportContext: PaySupportContext? = null,
    ): Either<NoMailAppError, Unit> {
        val body = emailMessageBodyResolver.resolve(type)
        val email = FeedbackEmail(
            address = paySupportContext?.address ?: getAddress(type),
            subject = paySupportContext?.subject ?: emailSubjectResolver.resolve(type),
            message = createMessage(type = type, body = body.withPaySupportContext(paySupportContext)),
            file = getFile(type = type, body = body, paySupportContext = paySupportContext),
        )

        val result = feedbackRepository.sendEmail(feedbackEmail = email)
        val shouldReportNoMailApp = paySupportContext != null && featureToggles.isPaySupportAddressChipEnabled

        return if (shouldReportNoMailApp) result else Unit.right()
    }

    private fun String.withPaySupportContext(paySupportContext: PaySupportContext?): String {
        return if (paySupportContext == null) this else "$this\n\n${paySupportContext.block}"
    }

    private suspend fun getFile(type: FeedbackEmailType, body: String, paySupportContext: PaySupportContext?): File? {
        return when {
            paySupportContext != null -> feedbackRepository.getZipLogFile(
                infoLogs = body.withPaySupportContext(paySupportContext),
                includeAppLog = false,
            )
            type is FeedbackEmailType.TangemPay -> null
            else -> feedbackRepository.getZipLogFile()
        }
    }

    private fun getAddress(type: FeedbackEmailType): String {
        return when {
            type is FeedbackEmailType.TangemPay.KycRejected -> PAERA_SUPPORT_EMAIL
            type is FeedbackEmailType.TangemPay -> TANGEM_SUPPORT_EMAIL
            type.walletMetaInfo?.isStart2Coin == true -> START2COIN_SUPPORT_EMAIL
            else -> TANGEM_SUPPORT_EMAIL
        }
    }

    private fun createMessage(type: FeedbackEmailType, body: String): String {
        val fullMessage = buildString {
            val title = emailMessageTitleResolver.resolve(type)
            append(title)

            skipLine()

            appendDisclaimerIfNeeded(type)

            append(body)
        }

        return truncateMessageIfNeeded(fullMessage)
    }

    private fun truncateMessageIfNeeded(message: String): String {
        val messageBytes = message.toByteArray(Charsets.UTF_8)

        return if (messageBytes.size > BINDER_MAX_SIZE_BYTES) {
            // Find a safe truncation point (avoid cutting in middle of UTF-8 chars)
            val truncatedBytes = messageBytes.sliceArray(0 until BINDER_MAX_SIZE_BYTES)
            String(truncatedBytes, Charsets.UTF_8)
        } else {
            message
        }
    }

    private fun StringBuilder.appendDisclaimerIfNeeded(type: FeedbackEmailType): StringBuilder {
        return when (type) {
            is FeedbackEmailType.ScanningProblem,
            is FeedbackEmailType.CurrencyDescriptionError,
            is FeedbackEmailType.PreActivatedWallet,
            is FeedbackEmailType.CardAttestationFailed,
            is FeedbackEmailType.BiometricsAuthenticationFailed,
            is FeedbackEmailType.AppUpdateProblem,
            is FeedbackEmailType.TangemPay.Dispute,
            is FeedbackEmailType.TangemPay.FeatureIsBeta,
            is FeedbackEmailType.TangemPay.KycRejected,
            -> this
            is FeedbackEmailType.DirectUserRequest,
            is FeedbackEmailType.BackupProblem,
            is FeedbackEmailType.RateCanBeBetter,
            is FeedbackEmailType.StakingProblem,
            is FeedbackEmailType.SwapProblem,
            is FeedbackEmailType.TransactionSendingProblem,
            is FeedbackEmailType.TangemPay.DirectUserRequest,
            is FeedbackEmailType.TangemPay.MoneyAccountRequest,
            is FeedbackEmailType.TangemPay.FailedIssueCard,
            is FeedbackEmailType.TangemPay.Withdrawal,
            -> {
                append(resources.getStringSafe(R.string.feedback_data_collection_message))
                skipLine()
            }
        }
    }
}