package com.tangem.tap.core

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.analytics.models.ExceptionAnalyticsEvent
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

internal class DefaultAppCoroutineScope @Inject constructor(
    dispatchers: CoroutineDispatcherProvider,
    private val analyticsExceptionHandler: AnalyticsExceptionHandler,
) : AppCoroutineScope {

    private val tag = "AppCoroutineScope"

    /**
     * The app is on the screen while its process is started: the system tells it a moment after the last activity
     * stops
     */
    override val isForeground: Flow<Boolean> = callbackFlow {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = LifecycleEventObserver { _, _ ->
            trySend(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        }
        lifecycle.addObserver(observer)
        awaitClose { lifecycle.removeObserver(observer) }
    }
        .flowOn(dispatchers.mainImmediate)
        .distinctUntilChanged()

    override val coroutineContext: CoroutineContext = SupervisorJob() +
        // keep IO dispatcher to avoid blocking Default with IO operations
        dispatchers.io +
        CoroutineName(tag) +
        CoroutineExceptionHandler { context, throwable ->
            val coroutineName = context[CoroutineName]?.name.orEmpty()
            logError(throwable, coroutineName)
        }

    private fun logError(throwable: Throwable, coroutineName: String) {
        TangemLogger.withTag(tag).e(
            messageString = "CoroutineName $coroutineName",
            throwable = throwable,
        )
        val event = ExceptionAnalyticsEvent(
            exception = throwable,
            params = mapOf(
                "source" to tag,
                "coroutineName" to coroutineName,
            ),
        )
        analyticsExceptionHandler.sendException(event)
    }
}