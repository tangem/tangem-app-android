package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_DERIVATION_PATH
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_EUR_DERIVATION_PATH
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.usecase.GetCustomerSummaryUseCase

class GetTangemPayProductsAvailabilityUseCase(
    private val isMoneyAccountPathOccupiedUseCase: IsMoneyAccountPathOccupiedUseCase,
    private val getCustomerSummaryUseCase: GetCustomerSummaryUseCase,
) {
    suspend operator fun invoke(userWalletId: UserWalletId): Either<TangemPayApiError, Set<TangemPayProduct>> = either {
        val summary = getCustomerSummaryUseCase(userWalletId).bind()
        TangemPayProduct.entries.filterTo(mutableSetOf()) { product ->
            product.isProductAvailable(summary = summary, userWalletId = userWalletId)
        }
    }

    private suspend fun TangemPayProduct.isProductAvailable(
        summary: CustomerSummary,
        userWalletId: UserWalletId,
    ): Boolean = when (this) {
        TangemPayProduct.BANKING_ACCOUNT -> {
            val moneyAccount = summary.moneyAccountUsd.activation
            moneyAccount.status.canStartActivation &&
                !isMoneyAccountPathOccupiedUseCase(userWalletId, MONEY_ACCOUNT_DERIVATION_PATH)
        }
        TangemPayProduct.BANKING_ACCOUNT_EUR -> {
            val moneyAccount = summary.moneyAccountEur?.activation
            moneyAccount != null && moneyAccount.status.canStartActivation &&
                !isMoneyAccountPathOccupiedUseCase(userWalletId, MONEY_ACCOUNT_EUR_DERIVATION_PATH)
        }
        TangemPayProduct.PAYMENT_ACCOUNT -> {
            val paymentAccount = summary.paymentAccount.activation
            paymentAccount.status.canStartActivation
        }
    }
}

private val CustomerSummary.MoneyAccountUsd.Activation.Status.canStartActivation: Boolean
    get() = when (this) {
        CustomerSummary.MoneyAccountUsd.Activation.Status.NOT_STARTED,
        CustomerSummary.MoneyAccountUsd.Activation.Status.FAILED,
        -> true
        CustomerSummary.MoneyAccountUsd.Activation.Status.UNAVAILABLE,
        CustomerSummary.MoneyAccountUsd.Activation.Status.PROCESSING,
        CustomerSummary.MoneyAccountUsd.Activation.Status.COMPLETED,
        CustomerSummary.MoneyAccountUsd.Activation.Status.DEACTIVATED,
        CustomerSummary.MoneyAccountUsd.Activation.Status.UNKNOWN,
        -> false
    }

private val CustomerSummary.MoneyAccountEur.Activation.Status.canStartActivation: Boolean
    get() = when (this) {
        CustomerSummary.MoneyAccountEur.Activation.Status.NOT_STARTED,
        CustomerSummary.MoneyAccountEur.Activation.Status.FAILED,
        -> true
        CustomerSummary.MoneyAccountEur.Activation.Status.UNAVAILABLE,
        CustomerSummary.MoneyAccountEur.Activation.Status.PROCESSING,
        CustomerSummary.MoneyAccountEur.Activation.Status.COMPLETED,
        CustomerSummary.MoneyAccountEur.Activation.Status.DEACTIVATED,
        CustomerSummary.MoneyAccountEur.Activation.Status.UNKNOWN,
        -> false
    }

private val CustomerSummary.PaymentAccount.Activation.Status.canStartActivation: Boolean
    get() = when (this) {
        CustomerSummary.PaymentAccount.Activation.Status.NOT_STARTED,
        CustomerSummary.PaymentAccount.Activation.Status.FAILED,
        -> true
        CustomerSummary.PaymentAccount.Activation.Status.UNAVAILABLE,
        CustomerSummary.PaymentAccount.Activation.Status.PROCESSING,
        CustomerSummary.PaymentAccount.Activation.Status.COMPLETED,
        CustomerSummary.PaymentAccount.Activation.Status.UNKNOWN,
        -> false
    }