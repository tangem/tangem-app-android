package com.tangem.domain.feedback.utils

import android.content.res.Resources
import com.tangem.core.res.getStringSafe
import com.tangem.domain.feedback.R
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.models.account.fiatCurrencyCode
import com.tangem.domain.tangempay.model.TangemPayTxHistoryItem

/**
 * Email subject resolver
 *
 * @property resources resources
 *
[REDACTED_AUTHOR]
 */
internal class EmailSubjectResolver(private val resources: Resources) {

    /** Resolve email message body by [type] */
    @Suppress("CyclomaticComplexMethod")
    fun resolve(type: FeedbackEmailType): String {
        return when (type) {
            is FeedbackEmailType.DirectUserRequest -> {
                if (type.walletMetaInfo.isStart2Coin == true) {
                    resources.getStringSafe(R.string.feedback_subject_support)
                } else {
                    resources.getStringSafe(R.string.feedback_subject_support_tangem)
                }
            }
            is FeedbackEmailType.BackupProblem -> resources.getStringSafe(R.string.common_backup_error)
            is FeedbackEmailType.RateCanBeBetter -> resources.getStringSafe(R.string.feedback_subject_rate_negative)
            is FeedbackEmailType.ScanningProblem -> resources.getStringSafe(R.string.feedback_subject_scan_failed)
            is FeedbackEmailType.TransactionSendingProblem,
            is FeedbackEmailType.StakingProblem,
            is FeedbackEmailType.SwapProblem,
            -> resources.getStringSafe(R.string.feedback_subject_tx_failed)
            is FeedbackEmailType.PreActivatedWallet -> {
                resources.getStringSafe(R.string.feedback_subject_pre_activated_wallet)
            }
            is FeedbackEmailType.CurrencyDescriptionError -> {
                resources.getStringSafe(R.string.feedback_token_description_error)
            }
            FeedbackEmailType.CardAttestationFailed -> "Card attestation failed"
            FeedbackEmailType.BiometricsAuthenticationFailed -> "Biometrics authentication failed"
            FeedbackEmailType.AppUpdateProblem -> resources.getStringSafe(R.string.feedback_subject_support_tangem)
            is FeedbackEmailType.TangemPay.DirectUserRequest -> "[Visa] {auto-filled subject}"
            is FeedbackEmailType.TangemPay.MoneyAccountRequest -> "[Visa] [${type.currency.fiatCurrencyCode} ACCOUNT]"
            is FeedbackEmailType.TangemPay.FailedIssueCard -> "[Visa] Failed to issue card"
            is FeedbackEmailType.TangemPay.Dispute -> when (type.item) {
                is TangemPayTxHistoryItem.Collateral -> "[Visa] Deposit/withdrawal"
                is TangemPayTxHistoryItem.Fee,
                is TangemPayTxHistoryItem.Spend,
                is TangemPayTxHistoryItem.Payment,
                -> "[Visa] [PAYMENT] Help"
            }
            is FeedbackEmailType.TangemPay.Withdrawal -> "[Visa] [WITHDRAWAL] {auto-filled subject}"
            is FeedbackEmailType.TangemPay.FeatureIsBeta -> "[Visa] General help"
            is FeedbackEmailType.TangemPay.KycRejected -> "Tangem Pay - [VISA] [KYC REJECTED]"
        }
    }
}