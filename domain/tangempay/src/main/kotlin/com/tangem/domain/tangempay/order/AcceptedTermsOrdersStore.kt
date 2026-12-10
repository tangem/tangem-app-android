package com.tangem.domain.tangempay.order

// TODO v_rodionov: #[REDACTED_TASK_KEY] remove once the backend moves the order off AWAITING_TERMS_ACCEPTANCE on accept
interface AcceptedTermsOrdersStore {

    suspend fun markAccepted(orderId: String)

    suspend fun isAccepted(orderId: String): Boolean

    suspend fun reset(orderId: String)
}