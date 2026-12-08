package com.tangem.features.earn.impl.picker.model

import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.features.earn.impl.picker.EarnHeroClips
import com.tangem.features.earn.impl.picker.EarnPickerHeroClip
import com.tangem.features.earn.impl.picker.EarnPickerHeroVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Plays one hero clip at a time. A switch away from a clip on screen keeps it until the next one is on disk, and
 * releases it only once the next one shows its first frame, so the hero can fade between them instead of dropping to the poster while
 * the next clip downloads. `null` leaves the poster.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class EarnPickerHeroPlayer(
    private val scope: CoroutineScope,
    private val videoFactory: LoopingVideoController.Factory,
    private val clips: EarnHeroClips,
) {

    private val controller = MutableStateFlow<LoopingVideoController?>(null)

    private var outgoing: LoopingVideoController? = null

    private var clip: EarnPickerHeroClip? = null

    private var shownClip: EarnPickerHeroClip? = null

    private var swapJob: Job? = null

    private var prefetchJob: Job? = null

    private var isRunning = false

    private var isReleased = false

    /**
     * `null` for a clip that failed before its first frame: the hero keeps the outgoing clip until the next one shows a
     * frame, and this one never will.
     */
    val state: StateFlow<LoopingVideoState?> = controller
        .flatMapLatest { shown ->
            shown?.state?.map { it.takeUnless(LoopingVideoState::isFailedBlank) } ?: flowOf(null)
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        controller
            .flatMapLatest { shown ->
                shown?.state?.map { shown to (it.surface.isFirstFrameShown || it.isFailed) } ?: flowOf(null to true)
            }
            // A late frame of the replaced clip must not release the clip that has just become the outgoing one.
            .filter { (shown, isSettled) -> isSettled && shown === controller.value }
            .onEach { releaseOutgoing() }
            .launchIn(scope)
    }

    fun show(clip: EarnPickerHeroClip?) {
        if (isReleased || clip == this.clip) return
        this.clip = clip
        swapJob?.cancel()
        when {
            clip == shownClip -> Unit
            clip == null || !isFrameOnScreen() -> swapTo(clip)
            else -> swapJob = scope.launch {
                // The controller retries a failed download, and a second failure leaves the poster.
                clips.download(clip.url)
                swapTo(clip)
            }
        }
    }

    /** Downloads the clips the user can switch to, so a switch waits only for the decoder. */
    fun prefetch(urls: List<String>) {
        if (isReleased) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch { clips.download(urls) }
    }

    fun setRunning(isRunning: Boolean) {
        this.isRunning = isRunning
        controller.value?.setRunning(isRunning = isRunning)
        outgoing?.setRunning(isRunning = isRunning)
    }

    /** The released controller stays the state: its surface outlives the exit transition. */
    fun release() {
        isReleased = true
        swapJob?.cancel()
        prefetchJob?.cancel()
        releaseOutgoing()
        controller.value?.release()
    }

    private fun isFrameOnScreen(): Boolean {
        val shown = controller.value?.state?.value ?: return false
        return shown.surface.isFirstFrameShown
    }

    private fun swapTo(next: EarnPickerHeroClip?) {
        val previous = controller.value
        releaseOutgoing()
        // Only a clip on screen is worth fading from: one without a frame yet goes at once.
        if (isFrameOnScreen()) outgoing = previous else previous?.release()
        shownClip = next
        controller.value = next?.let(::create)
    }

    private fun releaseOutgoing() {
        outgoing?.release()
        outgoing = null
    }

    private fun create(clip: EarnPickerHeroClip): LoopingVideoController {
        val created = videoFactory.createRemote(
            scope = scope,
            url = clip.url,
            cache = clips.cache,
            frameSize = clip.frameSize,
            diagnosticsSubject = EarnPickerHeroVideo.DIAGNOSTICS_SUBJECT,
        )
        if (isRunning) created.setRunning(isRunning = true)
        return created
    }
}

private val LoopingVideoState.isFailedBlank: Boolean
    get() = isFailed && !surface.isFirstFrameShown