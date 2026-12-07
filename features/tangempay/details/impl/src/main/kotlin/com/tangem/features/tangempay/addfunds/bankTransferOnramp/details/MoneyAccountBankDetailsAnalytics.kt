package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.DepositCurrency
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.DepositRail
import com.tangem.domain.tangempay.model.BankCredentials

internal class MoneyAccountBankDetailsAnalytics(
    private val analytics: AnalyticsEventHandler,
) : BankDetailsAnalytics {

    override fun onDetailsShown(credentials: BankCredentials) {
        analytics.send(
            MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(
                currency = DepositCurrency.of(credentials),
                rail = DepositRail.of(credentials),
            ),
        )
    }

    override fun onDetailsLoaded(credentials: List<BankCredentials>) {
        analytics.send(
            MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(
                currency = DepositCurrency.singleOf(credentials),
            ),
        )
    }

    override fun onLoadFailed() {
        analytics.send(MoneyAccountAnalyticsEvents.DetailsLoadFailed())
    }

    override fun onRetryClicked() {
        analytics.send(MoneyAccountAnalyticsEvents.DetailsRetryTapped())
    }

    override fun onFieldCopied(field: RequisiteField, credentials: BankCredentials) {
        analytics.send(
            MoneyAccountAnalyticsEvents.DetailsFieldCopied(
                field = field.toFieldName(),
                currency = DepositCurrency.of(credentials),
            ),
        )
    }

    override fun onShareClicked(credentials: BankCredentials) {
        analytics.send(MoneyAccountAnalyticsEvents.DetailsShared(currency = DepositCurrency.of(credentials)))
    }

    private fun RequisiteField.toFieldName(): String = when (this) {
        RequisiteField.ACCOUNT_NUMBER -> "account_number"
        RequisiteField.CLABE -> "clabe"
        RequisiteField.IBAN -> "iban"
        RequisiteField.BIC -> "bic"
        RequisiteField.ROUTING_NUMBER -> "routing_number"
        RequisiteField.BENEFICIARY_NAME -> "beneficiary"
        RequisiteField.BENEFICIARY_ADDRESS -> "beneficiary_address"
        RequisiteField.BANK_NAME -> "bank_name"
        RequisiteField.BANK_ADDRESS -> "bank_address"
        RequisiteField.PAYMENT_REFERENCE -> "payment_reference"
    }
}