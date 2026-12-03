package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.DepositCurrency
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.DepositRail
import com.tangem.domain.tangempay.model.BankCredentials

internal class MoneyAccountBankDetailsAnalytics(
    private val analytics: AnalyticsEventHandler,
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
) : BankDetailsAnalytics {

    override fun onDetailsShown(credentials: BankCredentials) {
        val currency = credentials.reportedCurrency()
        analytics.send(
            MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(
                currency = currency,
                rail = DepositRail.of(credentials).takeIf { currency != null },
            ),
        )
    }

    override fun onDetailsLoaded(credentials: List<BankCredentials>) {
        analytics.send(
            MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(
                currency = DepositCurrency.singleOf(credentials)?.takeIfReported(),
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
                currency = credentials.reportedCurrency(),
            ),
        )
    }

    override fun onShareClicked(credentials: BankCredentials) {
        analytics.send(MoneyAccountAnalyticsEvents.DetailsShared(currency = credentials.reportedCurrency()))
    }

    private fun BankCredentials.reportedCurrency(): DepositCurrency? = DepositCurrency.of(this).takeIfReported()

    private fun DepositCurrency.takeIfReported(): DepositCurrency? =
        takeIf { this == DepositCurrency.EUR || moneyAccountFeatureToggles.isMxnEnabled }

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