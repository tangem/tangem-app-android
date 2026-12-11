package com.tangem.domain.tangempay.order

import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState

// TODO v_rodionov: #[REDACTED_TASK_KEY] remove once the backend moves the order on after accept and signature
interface LocallyCompletedOrderStepsStore {

    suspend fun markCompleted(orderId: String, step: MoneyAccountEurActivationState.Issuing.Step)

    suspend fun isCompleted(orderId: String, step: MoneyAccountEurActivationState.Issuing.Step): Boolean

    suspend fun reset(orderId: String)
}