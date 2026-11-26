package com.tangem.tap.common.analytics.appsflyer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PendingPredictionsDeeplink @Inject constructor() {

    val pending: StateFlow<Delivery?>
        field = MutableStateFlow<Delivery?>(null)

    fun set(delivery: Delivery) {
        pending.value = delivery
    }

    fun consume(delivery: Delivery): Boolean = pending.compareAndSet(delivery, null)

    fun clear() {
        pending.value = null
    }

    enum class Delivery { Click, Deferred }
}