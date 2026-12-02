package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.catch
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.model.CardActivationOrder
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.TangemPayOrderInfo
import com.tangem.domain.tangempay.model.isValidCardLastDigits
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.repository.CustomerOrderRepository
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch

@Suppress("LongParameterList")
class ActivatePlasticCardUseCase(
    private val startOrderUseCase: StartOrderUseCase,
    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private val customerOrderRepository: CustomerOrderRepository,
    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private val startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private val appCoroutineScope: AppCoroutineScope,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        activationOrder: CardActivationOrder,
        idempotencyKey: String,
    ): Either<TangemPayApiError, Unit> = either {
        ensure(activationOrder.lastFourDigits.isValidCardLastDigits()) { TangemPayApiError.Unspecified }

        if (tangemPayFeatureToggles.isPlasticOrderFrameworkEnabled) {
            startOrderUseCase(
                userWalletId = userWalletId,
                launch = OrderLaunch.Create(
                    request = CustomerOrderRequest.CardActivation(order = activationOrder),
                    idempotencyKey = idempotencyKey,
                ),
            ).bind()
        } else {
            activateViaLegacyPolling(
                userWalletId = userWalletId,
                activationOrder = activationOrder,
                idempotencyKey = idempotencyKey,
            )
        }
    }

    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private suspend fun Raise<TangemPayApiError>.activateViaLegacyPolling(
        userWalletId: UserWalletId,
        activationOrder: CardActivationOrder,
        idempotencyKey: String,
    ) {
        val order = catch(
            block = {
                customerOrderRepository
                    .createOrder(
                        userWalletId = userWalletId,
                        request = CustomerOrderRequest.CardActivation(order = activationOrder),
                        idempotencyKey = idempotencyKey,
                    )
                    .bind()
            },
            catch = { handleError(it) },
        )

        paymentAccountStatusFetcher.invoke(userWalletId)
        paymentAccountStatusFetcher.markCardActivating(
            userWalletId = userWalletId,
            productInstanceId = activationOrder.productInstanceId,
        )

        appCoroutineScope.launch {
            startTangemPayOrderPollingUseCase(
                order = TangemPayOrderInfo.fromOrder(order),
                userWalletId = userWalletId,
            )
        }
    }

    private fun Raise<TangemPayApiError>.handleError(throwable: Throwable): Nothing {
        TangemLogger.e("Error in ActivatePlasticCardUseCase", throwable)
        raise(TangemPayApiError.Unspecified)
    }
}