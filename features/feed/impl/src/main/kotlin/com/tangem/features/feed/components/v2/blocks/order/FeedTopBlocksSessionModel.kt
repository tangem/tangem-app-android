package com.tangem.features.feed.components.v2.blocks.order

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * What the top-blocks row keeps for a session: the product card order and the auto-scroll hint. A session is this

 */
@ModelScoped
internal class FeedTopBlocksSessionModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val firstProductCardStore: FeedFirstProductCardStore,
) : Model() {

    /** Product card block keys in session order, `null` until the previous session is read. */
    val productCardKeys: StateFlow<List<String>?>
        field = MutableStateFlow(null)

    private var previousFirst: String? = null
    private var isFirstShownTaken = false
    private var isAutoScrollHintUsed = false

    init {
        modelScope.launch {
            val stored = runSuspendCatching { firstProductCardStore.get() }
                .onFailure { TangemLogger.e("Failed to read the first Shtorka product card", it) }
                .getOrNull()

            previousFirst = stored
            productCardKeys.value = rotatedProductCardKeys(stored)
        }
    }

    /**
     * Remembers the card the row led with when the user first saw product cards, for the next session to start after
     * it. Only the first call of a session counts: a card that hides or appears later doesn't change what was shown.
     */
    fun onFirstProductCardShown(blockKey: String) {
        if (isFirstShownTaken) return
        isFirstShownTaken = true
        if (blockKey == previousFirst) return

        modelScope.launch {
            runSuspendCatching { firstProductCardStore.set(blockKey) }
                .onFailure { TangemLogger.e("Failed to save the first Shtorka product card", it) }
        }
    }

    /** `true` only for the first call of the session, so the hint never runs twice. */
    fun useAutoScrollHint(): Boolean {
        if (isAutoScrollHintUsed) return false
        isAutoScrollHintUsed = true
        return true
    }
}