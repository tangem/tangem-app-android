package com.tangem.features.moneyaccount.main.model

import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal sealed interface MoneyAccountRowSheetConfig {

    @Serializable
    data class Activation(
        @SerialName("user_wallet_id") val userWalletId: UserWalletId,
    ) : MoneyAccountRowSheetConfig

    @Serializable
    data class AcceptTerms(
        @SerialName("user_wallet_id") val userWalletId: UserWalletId,
        @SerialName("order_id") val orderId: String,
        @SerialName("terms_documents") val termsDocuments: List<TermsDocument>,
    ) : MoneyAccountRowSheetConfig

    @Serializable
    data class PaySupportAddress(
        @SerialName("address") val address: String,
        @SerialName("source_id") val sourceId: String,
        @SerialName("logs_path") val logsPath: String?,
    ) : MoneyAccountRowSheetConfig
}