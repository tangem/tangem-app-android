package com.tangem.core.local.connection

import kotlinx.coroutines.flow.*

fun <T> Flow<T>.mapOnConnectionLost(
    networkConnectionManager: NetworkConnectionManager,
    transform: (T) -> T,
): Flow<T> {
    return flatMapLatest { value ->
        networkConnectionManager.isOnline
            .map { isOnline -> !isOnline }
            .runningReduce { hasGoneOffline, isOffline -> hasGoneOffline || isOffline }
            .map { hasGoneOffline -> if (hasGoneOffline) transform(value) else value }
            .distinctUntilChanged()
    }
}