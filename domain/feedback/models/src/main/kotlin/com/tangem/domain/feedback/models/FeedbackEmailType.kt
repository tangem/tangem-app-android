package com.tangem.domain.feedback.models

import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.tangempay.model.TangemPayTxHistoryItem

/**
 * Email feedback type
 *
[REDACTED_AUTHOR]
 */
sealed interface FeedbackEmailType {

    val walletMetaInfo: WalletMetaInfo?

    /** User initiate request yourself. Example, button on DetailsScreen or OnboardingScreen */
    data class DirectUserRequest(override val walletMetaInfo: WalletMetaInfo) : FeedbackEmailType

    /** User rate the app as "can be better" */
    data class RateCanBeBetter(override val walletMetaInfo: WalletMetaInfo) : FeedbackEmailType

    /** User has problem with backup */
    data class BackupProblem(override val walletMetaInfo: WalletMetaInfo) : FeedbackEmailType

    /** User has problem with scanning */
    data object ScanningProblem : FeedbackEmailType {
        override val walletMetaInfo: WalletMetaInfo? = null
    }

    /** User has problem with sending transaction */
    data class TransactionSendingProblem(override val walletMetaInfo: WalletMetaInfo) : FeedbackEmailType

    /** User has problem with staking */
    data class StakingProblem(
        override val walletMetaInfo: WalletMetaInfo,
        val validatorName: String?,
        val transactionTypes: List<String>,
        val unsignedTransactions: List<String?>,
    ) : FeedbackEmailType

    data class SwapProblem(
        override val walletMetaInfo: WalletMetaInfo,
        val providerName: String,
        val txId: String,
    ) : FeedbackEmailType

    /**
     * Error in currency description
     *
     * @property currencyId   currency id
     * @property currencyName currency name
     */
    data class CurrencyDescriptionError(val currencyId: String, val currencyName: String) : FeedbackEmailType {
        override val walletMetaInfo: WalletMetaInfo? = null
    }

    data class PreActivatedWallet(override val walletMetaInfo: WalletMetaInfo) : FeedbackEmailType

    data object CardAttestationFailed : FeedbackEmailType {
        override val walletMetaInfo: WalletMetaInfo? = null
    }

    data object BiometricsAuthenticationFailed : FeedbackEmailType {
        override val walletMetaInfo: WalletMetaInfo? = null
    }

    data object AppUpdateProblem : FeedbackEmailType {
        override val walletMetaInfo: WalletMetaInfo? = null
    }

    sealed class TangemPay : FeedbackEmailType {
        abstract val customerId: String

        data class DirectUserRequest(
            override val walletMetaInfo: WalletMetaInfo,
            override val customerId: String,
        ) : TangemPay()

        data class MoneyAccountRequest(
            override val walletMetaInfo: WalletMetaInfo,
            override val customerId: String,
            val currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
        ) : TangemPay()

        data class FailedIssueCard(
            override val walletMetaInfo: WalletMetaInfo,
            override val customerId: String,
        ) : TangemPay()

        data class Dispute(
            val item: TangemPayTxHistoryItem,
            override val walletMetaInfo: WalletMetaInfo,
            override val customerId: String,
        ) : TangemPay()

        data class Withdrawal(
            override val walletMetaInfo: WalletMetaInfo,
            override val customerId: String,
            val providerName: String,
            val txId: String,
        ) : TangemPay()

        data class FeatureIsBeta(
            override val walletMetaInfo: WalletMetaInfo,
            override val customerId: String,
        ) : TangemPay()

        data class KycRejected(
            override val walletMetaInfo: WalletMetaInfo,
            override val customerId: String,
        ) : TangemPay()
    }
}