package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.ProductActivationTracker
import com.tangem.domain.moneyaccount.model.IssueMoneyAccountError
import com.tangem.domain.moneyaccount.model.MoneyAccountActivationError
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.MoneyAccountDepositCredentials
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.time.TimeSource

@Suppress("LongParameterList")
class IssueMoneyAccountUseCase(
    private val activateMoneyAccountUseCase: ActivateMoneyAccountUseCase,
    private val orderRepository: TangemPayOrderRepository,
    private val pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
    private val onboardingRepository: OnboardingRepository,
    private val analytics: AnalyticsEventHandler,
    private val appCoroutineScope: AppCoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        currency: MoneyAccountCurrency,
    ): Either<IssueMoneyAccountError, Unit> = issue(userWalletId, currency).onRight {
        val tracker = eurActivationTracker(userWalletId = userWalletId, currency = currency)
        appCoroutineScope.launch { pollStatuses(userWalletId = userWalletId, tracker = tracker) }
    }

    private suspend fun issue(
        userWalletId: UserWalletId,
        currency: MoneyAccountCurrency,
    ): Either<IssueMoneyAccountError, Unit> = either {
        val depositCredentials = activateMoneyAccountUseCase(
            userWalletId = userWalletId,
            currency = currency,
        )
            .mapLeft { error ->
                when (error) {
                    MoneyAccountActivationError.UserCancelled -> IssueMoneyAccountError.UserCancelled
                    MoneyAccountActivationError.PersistenceFailed,
                    MoneyAccountActivationError.Unknown,
                    -> IssueMoneyAccountError.Failed
                }
            }
            .bind()

        orderRepository.createOrder(
            userWalletId = userWalletId,
            request = createOrderRequest(currency = currency, depositCredentials = depositCredentials),
            idempotencyKey = UUID.randomUUID().toString(),
        )
            .mapLeft { IssueMoneyAccountError.Failed }
            .map {}
            .bind()
    }

    private fun eurActivationTracker(
        userWalletId: UserWalletId,
        currency: MoneyAccountCurrency,
    ): ProductActivationTracker? = when (currency) {
        MoneyAccountCurrency.USD -> null
        MoneyAccountCurrency.EUR -> ProductActivationTracker(
            orderedProducts = setOf(TangemPayProduct.BANKING_ACCOUNT_EUR),
            plan = onboardingRepository.getSavedCustomerInfo(userWalletId)?.tariffPlan?.plan,
            orderedAt = timeSource.markNow(),
        )
    }

    private suspend fun pollStatuses(userWalletId: UserWalletId, tracker: ProductActivationTracker?) {
        pollTangemPayAccountStatusesUseCase(userWalletId).collect { state ->
            tracker?.onState(state)?.forEach(analytics::send)
        }
        tracker?.onPollingStopped()?.forEach(analytics::send)
    }

    private fun createOrderRequest(
        currency: MoneyAccountCurrency,
        depositCredentials: MoneyAccountDepositCredentials,
    ): CustomerOrderRequest = when (currency) {
        MoneyAccountCurrency.USD -> CustomerOrderRequest.AccountIssueBankingUsd(depositCredentials = depositCredentials)
        MoneyAccountCurrency.EUR -> CustomerOrderRequest.AccountIssueBankingEur(depositCredentials = depositCredentials)
    }
}