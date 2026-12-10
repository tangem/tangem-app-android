package com.tangem.domain.tangempay.order

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.TangemPayOrder

interface TangemPayOrderRepository {

    suspend fun getOrder(userWalletId: UserWalletId, orderId: String): Either<TangemPayApiError, TangemPayOrder>

    suspend fun findOrders(
        userWalletId: UserWalletId,
        types: Set<TangemPayOrder.Type>,
        statuses: Set<TangemPayOrder.Status>,
    ): Either<TangemPayApiError, List<TangemPayOrder>>

    suspend fun createOrder(
        userWalletId: UserWalletId,
        request: CustomerOrderRequest,
        idempotencyKey: String,
    ): Either<TangemPayApiError, TangemPayOrder>

    suspend fun reportBankOfframpTransferSent(
        userWalletId: UserWalletId,
        orderId: String,
        idempotencyKey: String,
    ): Either<TangemPayApiError, Unit>

    suspend fun acceptAccountIssueTerms(
        userWalletId: UserWalletId,
        orderId: String,
        documentIds: List<String>,
        idempotencyKey: String,
    ): Either<TangemPayApiError, Unit>

    suspend fun completeAccountIssueVerificationAction(
        userWalletId: UserWalletId,
        orderId: String,
        idempotencyKey: String,
    ): Either<TangemPayApiError, Unit>

    suspend fun getAccountIssueWalletMessage(
        userWalletId: UserWalletId,
        orderId: String,
    ): Either<TangemPayApiError, String>

    suspend fun submitAccountIssueWalletSignature(
        userWalletId: UserWalletId,
        orderId: String,
        message: String,
        signature: String,
        idempotencyKey: String,
    ): Either<TangemPayApiError, Unit>

    suspend fun cancelOrder(userWalletId: UserWalletId, orderId: String): Either<TangemPayApiError, Unit>
}