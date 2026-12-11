package com.tangem.data.tangempay.util

import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.spend.datasource.tangempay.models.response.CustomerSummaryResponse
import com.tangem.utils.converter.Converter
import javax.inject.Inject

internal class CustomerSummaryConverter @Inject constructor(
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
) : Converter<CustomerSummaryResponse.Result, CustomerSummary> {

    override fun convert(value: CustomerSummaryResponse.Result): CustomerSummary {
        return CustomerSummary(
            customerId = value.customerId,
            customerStatus = CustomerSummary.CustomerStatus.fromString(value.customerStatus),
            isHidden = value.isHidden,
            kycStatus = CustomerSummary.KycStatus.fromString(value.kycStatus),
            paymentAccount = convertPaymentAccount(value.paymentAccount),
            moneyAccountUsd = convertMoneyAccountUsd(value.bankingAccount),
            moneyAccountEur = value.bankingAccountEur
                ?.takeIf { moneyAccountFeatureToggles.isEurEnabled }
                ?.let(::convertMoneyAccountEur),
        )
    }

    private fun convertPaymentAccount(value: CustomerSummaryResponse.PaymentAccount): PaymentAccount {
        return PaymentAccount(
            id = value.id,
            activation = PaymentAccount.Activation(
                status = PaymentAccount.Activation.Status.fromString(value.activation.status),
                step = value.activation.step?.let(PaymentAccount.Activation.Step::fromString),
                failureReason = value.activation.failureReason
                    ?.let(PaymentAccount.Activation.FailureReason::fromString),
            ),
            cards = CustomerSummary.Cards(
                active = value.cards.active,
                frozen = value.cards.frozen,
                pending = value.cards.pending,
            ),
        )
    }

    private fun convertMoneyAccountUsd(value: CustomerSummaryResponse.BankingAccountUsd): MoneyAccountUsd {
        return MoneyAccountUsd(
            id = value.id,
            activation = MoneyAccountUsd.Activation(
                status = MoneyAccountUsd.Activation.Status.fromString(value.activation.status),
                step = value.activation.step?.let(MoneyAccountUsd.Activation.Step::fromString),
                failureReason = value.activation.failureReason
                    ?.let(MoneyAccountUsd.Activation.FailureReason::fromString),
            ),
        )
    }

    private fun convertMoneyAccountEur(value: CustomerSummaryResponse.BankingAccountEur): MoneyAccountEur {
        return MoneyAccountEur(
            id = value.id,
            orderId = value.orderId,
            activation = MoneyAccountEur.Activation(
                status = MoneyAccountEur.Activation.Status.fromString(value.activation.status),
                step = value.activation.step?.let(MoneyAccountEur.Activation.Step::fromString),
                failureReason = value.activation.failureReason
                    ?.let(MoneyAccountEur.Activation.FailureReason::fromString),
            ),
        )
    }
}