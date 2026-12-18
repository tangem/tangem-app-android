package com.tangem.utils.coroutines

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

interface AppCoroutineScope : CoroutineScope {

    /**
     * Whether the app is on the screen: at least one of its activities is started. It tells the state at once and then
     * each time it changes. A scope that knows nothing of it says that it always is, so the work that waits for the
     * foreground is never held back
     */
    val isForeground: Flow<Boolean> get() = flowOf(true)
}

/**
 * Runs [block] while the app is on the screen. When the app goes to the background the block is cancelled, and when
 * the app comes back it starts again from its beginning, so what it does must be able to go on from where it was
 * stopped. A block that returns is done: it does not run again, and the job completes.
 *
 * The system may stop the network and the process of an app that is not on the screen, so a block that makes requests
 * is stopped on purpose instead of being left to fail in the background.
 *
 * @param foreground whether the app is on the screen, see [AppCoroutineScope.isForeground]
 */
fun CoroutineScope.replayOnForeground(foreground: Flow<Boolean>, block: suspend CoroutineScope.() -> Unit): Job {
    return launch {
        foreground
            .distinctUntilChanged()
            .transformLatest { isForeground ->
                if (isForeground) {
                    coroutineScope { block() }
                    emit(Unit)
                }
            }
            .first()
    }
}

/** [replayOnForeground] for the foreground state the app scope knows, see [AppCoroutineScope.isForeground] */
fun AppCoroutineScope.replayOnForeground(block: suspend CoroutineScope.() -> Unit): Job {
    return replayOnForeground(foreground = isForeground, block = block)
}