package com.tangem.features.earn.impl.picker.model

import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.media.RemoteClipCache
import com.tangem.features.earn.impl.picker.EarnPickerHeroClip
import com.tangem.features.earn.impl.picker.EarnPickerHeroVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/**
 * Plays one hero clip at a time: another clip releases the playing one, since every controller holds a player of its
 * own. `null` leaves the poster.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class EarnPickerHeroPlayer(
    private val scope: CoroutineScope,
    private val videoFactory: LoopingVideoController.Factory,
    private val cache: RemoteClipCache,
) {

    private val controller = MutableStateFlow<LoopingVideoController?>(null)

    private var clip: EarnPickerHeroClip? = null

    private var isRunning = false

    val state: StateFlow<LoopingVideoState?> = controller
        .flatMapLatest { it?.state ?: flowOf(null) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    fun show(clip: EarnPickerHeroClip?) {
        if (clip == this.clip) return
        this.clip = clip
        controller.value?.release()
        controller.value = clip?.let(::create)
    }

    fun setRunning(isRunning: Boolean) {
        this.isRunning = isRunning
        controller.value?.setRunning(isRunning = isRunning)
    }

    /** The released controller stays the state: its surface outlives the exit transition. */
    fun release() {
        controller.value?.release()
    }

    private fun create(clip: EarnPickerHeroClip): LoopingVideoController {
        val created = videoFactory.createRemote(
            scope = scope,
            url = clip.url,
            cache = cache,
            frameSize = clip.frameSize,
            diagnosticsSubject = EarnPickerHeroVideo.DIAGNOSTICS_SUBJECT,
        )
        if (isRunning) created.setRunning(isRunning = true)
        return created
    }
}