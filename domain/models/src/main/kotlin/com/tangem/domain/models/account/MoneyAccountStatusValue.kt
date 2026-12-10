package com.tangem.domain.models.account

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.balance.BalanceContribution
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.math.BigDecimal
import java.math.RoundingMode

@Serializable
sealed class MoneyAccountStatusValue {

    abstract val source: StatusSource

    val totalFiatBalance: TotalFiatBalance
        get() {
            val balance = (this as? Account)?.balance
                ?: return TotalFiatBalance.Loaded(amount = SerializedBigDecimal.ZERO, source = source)
            val fiatRate = balance.fiatRate ?: return TotalFiatBalance.Failed

            return TotalFiatBalance.Loaded(
                amount = balance.cryptoAmount.multiply(fiatRate),
                source = source,
            )
        }

    @Serializable
    data object Empty : MoneyAccountStatusValue() {
        override val source: StatusSource = StatusSource.ACTUAL
    }

    @Serializable
    sealed class Onboarding : MoneyAccountStatusValue() {

        abstract val customerId: String

        fun copySealed(source: StatusSource): Onboarding = when (this) {
            is NotStarted -> copy(source = source)
            is Activating -> copy(source = source)
            is ActionRequired -> copy(source = source)
            is Failed -> copy(source = source)
        }

        @Serializable
        data class NotStarted(
            @SerialName("source") override val source: StatusSource,
            @SerialName("customer_id") override val customerId: String,
        ) : Onboarding()

        @Serializable
        data class Activating(
            @SerialName("source") override val source: StatusSource,
            @SerialName("customer_id") override val customerId: String,
            @SerialName("step") val step: Step,
        ) : Onboarding() {

            @Serializable
            enum class Step {
                @SerialName("verification")
                VERIFICATION,

                @SerialName("issuing")
                ISSUING,

                @SerialName("awaiting_deposit")
                AWAITING_DEPOSIT,
            }
        }

        @Serializable
        data class ActionRequired(
            @SerialName("source") override val source: StatusSource,
            @SerialName("customer_id") override val customerId: String,
            @SerialName("order_id") val orderId: String,
            @SerialName("action") val action: Action,
        ) : Onboarding() {

            @Serializable
            sealed class Action {

                @Serializable
                @SerialName("accept_terms")
                data class AcceptTerms(
                    @SerialName("terms_documents") val termsDocuments: List<TermsDocument>,
                ) : Action()

                @Serializable
                @SerialName("complete_verification")
                data class CompleteVerification(
                    @SerialName("verification_url") val verificationUrl: String,
                ) : Action()

                @Serializable
                @SerialName("sign_wallet_message")
                data object SignWalletMessage : Action()

                @Serializable
                @SerialName("complete_additional_kyc")
                data object CompleteAdditionalKyc : Action()
            }

            @Serializable
            data class TermsDocument(
                @SerialName("id") val id: String,
                @SerialName("display_name") val displayName: String,
                @SerialName("url") val url: String,
            )
        }

        @Serializable
        data class Failed(
            @SerialName("source") override val source: StatusSource,
            @SerialName("customer_id") override val customerId: String,
            @SerialName("reason") val reason: Reason,
        ) : Onboarding() {

            @Serializable
            enum class Reason {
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
    }

    @Serializable
    sealed class Account : MoneyAccountStatusValue() {

        abstract val customerId: String
        abstract val cryptoCurrency: CryptoCurrency.Token
        abstract val balance: Balance?
        abstract val error: Error?

        val cryptoCurrencyStatus: CryptoCurrencyStatus?
            get() = balance?.let { accountBalance ->
                statusOf(
                    currency = cryptoCurrency,
                    amount = accountBalance.cryptoAmount,
                    fiatRate = accountBalance.fiatRate,
                )
            }

        fun copySealed(
            source: StatusSource = this.source,
            balance: Balance? = this.balance,
            error: Error? = this.error,
        ): Account = when (this) {
            is Active -> copy(source = source, balance = balance, error = error)
        }

        fun statusOf(
            currency: CryptoCurrency,
            amount: SerializedBigDecimal,
            fiatRate: SerializedBigDecimal?,
        ): CryptoCurrencyStatus? {
            val accountBalance = balance ?: return null
            return CryptoCurrencyStatus(
                currency = currency,
                value = depositCryptoCurrencyStatusValue(
                    amount = amount,
                    fiatRate = fiatRate,
                    depositAddress = accountBalance.depositAddress,
                    source = source,
                    contributions = accountBalance.contributions.takeIf { currency.id == cryptoCurrency.id }.orEmpty(),
                ),
            )
        }

        @Serializable
        data class Active(
            @SerialName("source") override val source: StatusSource,
            @SerialName("crypto_currency") override val cryptoCurrency: CryptoCurrency.Token,
            @SerialName("balance") override val balance: Balance?,
            @SerialName("customer_id") override val customerId: String,
            @SerialName("product_instance_id") val productInstanceId: String,
            @SerialName("error") override val error: Error?,
            @SerialName("is_bank_offramp_available") val isBankOfframpAvailable: Boolean? = null,
            @SerialName("is_kyc_additional_info_required") val isKycAdditionalInfoRequired: Boolean,
        ) : Account()
    }

    @Serializable
    sealed class Error : MoneyAccountStatusValue() {

        @Serializable
        data object ExposedDevice : Error() {
            override val source: StatusSource = StatusSource.ACTUAL
        }

        @Serializable
        data object Unavailable : Error() {
            override val source: StatusSource = StatusSource.ACTUAL
        }

        @Serializable
        data object NotSynced : Error() {
            override val source: StatusSource = StatusSource.ACTUAL
        }
    }

    @Serializable
    data class Balance(
        @SerialName("crypto_amount") val cryptoAmount: SerializedBigDecimal,
        @SerialName("deposit_address") val depositAddress: String,
        @SerialName("currency_code") val currencyCode: String,
        @SerialName("fiat_rate") val fiatRate: SerializedBigDecimal?,
        @SerialName("fiat_rate_usd") val fiatRateUSD: SerializedBigDecimal? = null,
        @Transient val contributions: List<BalanceContribution> = emptyList(),
    ) {
        val displayedAmount: BigDecimal
            get() = if (cryptoAmount < MIN_DISPLAYED_AMOUNT) {
                cryptoAmount
            } else {
                cryptoAmount.setScale(DISPLAYED_AMOUNT_DECIMALS, RoundingMode.DOWN)
            }

        private companion object {
            const val DISPLAYED_AMOUNT_DECIMALS = 2
            val MIN_DISPLAYED_AMOUNT = BigDecimal("0.01")
        }
    }
}