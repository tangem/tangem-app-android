package com.tangem.spend.datasource.tangempay.entity

import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface MoneyAccountStatusValueDM {

    @Serializable
    @SerialName("empty")
    data object Empty : MoneyAccountStatusValueDM

    @Serializable
    @SerialName("activating")
    data class Activating(
        @SerialName("customer_id") val customerId: String,
        @SerialName("step") val step: StepDM,
    ) : MoneyAccountStatusValueDM {

        @Serializable
        enum class StepDM {
            @SerialName("verification")
            VERIFICATION,

            @SerialName("issuing")
            ISSUING,

            @SerialName("awaiting_deposit")
            AWAITING_DEPOSIT,
        }
    }

    @Serializable
    @SerialName("action_required")
    data class ActionRequired(
        @SerialName("customer_id") val customerId: String,
        @SerialName("order_id") val orderId: String,
        @SerialName("action") val action: ActionDM,
    ) : MoneyAccountStatusValueDM {

        @Serializable
        sealed interface ActionDM {

            @Serializable
            @SerialName("accept_terms")
            data class AcceptTerms(
                @SerialName("terms_documents") val termsDocuments: List<TermsDocumentDM>,
            ) : ActionDM

            @Serializable
            @SerialName("complete_verification")
            data class CompleteVerification(
                @SerialName("verification_url") val verificationUrl: String,
            ) : ActionDM

            @Serializable
            @SerialName("sign_wallet_message")
            data object SignWalletMessage : ActionDM

            @Serializable
            @SerialName("complete_additional_kyc")
            data object CompleteAdditionalKyc : ActionDM
        }

        @Serializable
        data class TermsDocumentDM(
            @SerialName("id") val id: String,
            @SerialName("display_name") val displayName: String,
            @SerialName("url") val url: String,
        )
    }

    @Serializable
    @SerialName("failed")
    data class Failed(
        @SerialName("customer_id") val customerId: String,
        @SerialName("reason") val reason: ReasonDM? = null,
    ) : MoneyAccountStatusValueDM {

        @Serializable
        enum class ReasonDM {
            @SerialName("rejected")
            REJECTED,

            @SerialName("expired")
            EXPIRED,

            @SerialName("technical")
            TECHNICAL,

            @SerialName("unknown")
            UNKNOWN,
        }
    }

    @Serializable
    @SerialName("active_account")
    data class ActiveAccount(
        @SerialName("customer_id") val customerId: String,
        @SerialName("product_instance_id") val productInstanceId: String? = null,
        @SerialName("balance") val balance: BalanceDM?,
        @SerialName("is_kyc_additional_info_required") val isKycAdditionalInfoRequired: Boolean = false,
    ) : MoneyAccountStatusValueDM

    @Serializable
    data class BalanceDM(
        @SerialName("crypto_amount") val cryptoAmount: SerializedBigDecimal,
        @SerialName("deposit_address") val depositAddress: String,
        @SerialName("currency_code") val currencyCode: String,
        @SerialName("fiat_rate") val fiatRate: SerializedBigDecimal?,
        @SerialName("fiat_rate_usd") val fiatRateUSD: SerializedBigDecimal? = null,
    )
}