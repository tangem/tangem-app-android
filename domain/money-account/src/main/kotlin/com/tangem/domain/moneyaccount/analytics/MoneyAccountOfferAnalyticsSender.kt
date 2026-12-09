package com.tangem.domain.moneyaccount.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.ProductSet
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.GetCustomerSummaryUseCase

class MoneyAccountOfferAnalyticsSender(
    private val getCustomerSummaryUseCase: GetCustomerSummaryUseCase,
    private val onboardingRepository: OnboardingRepository,
    private val analytics: AnalyticsEventHandler,
) {

    suspend fun onOfferOpened(userWalletId: UserWalletId, currency: MoneyAccountCurrency) {
        val heldProducts = getCustomerSummaryUseCase(userWalletId).getOrNull()?.heldProducts().orEmpty()

        analytics.send(
            MoneyAccountAnalyticsEvents.OpenAccountScreenOpened(
                currency = currency,
                plan = onboardingRepository.getSavedCustomerInfo(userWalletId)?.tariffPlan?.plan,
                products = ProductSet.of(heldProducts),
            ),
        )
    }

    private fun CustomerSummary.heldProducts(): Set<TangemPayProduct> = buildSet {
        if (paymentAccount.activation.status == CustomerSummary.PaymentAccount.Activation.Status.COMPLETED) {
            add(TangemPayProduct.PAYMENT_ACCOUNT)
        }
        if (moneyAccountUsd.activation.status == CustomerSummary.MoneyAccountUsd.Activation.Status.COMPLETED) {
            add(TangemPayProduct.BANKING_ACCOUNT)
        }
    }
}