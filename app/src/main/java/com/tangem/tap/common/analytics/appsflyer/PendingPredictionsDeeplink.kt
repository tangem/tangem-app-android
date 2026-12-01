package com.tangem.tap.common.analytics.appsflyer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PendingPredictionsDeeplink @Inject constructor() {

    val isPending: StateFlow<Boolean>
        field = MutableStateFlow(false)

    fun set() {
        isPending.value = true
    }

    fun consume(): Boolean = isPending.compareAndSet(true, false)
}