package com.tangem.features.collectibles.impl.stories.ui.state

import android.view.SurfaceView
import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList

/**
 * State of the Collectibles stories screen.
 *
 * @property currentIndex index of the displayed slide; also drives the button label and the hold on the last frame.
 * @property onNextSlideClick tap on the right half of the screen; does nothing on the last slide.
 * @property onPreviousSlideClick tap on the left half of the screen; does nothing on the first slide.
 * @property onContinueClick main button click: moves forward, and from the last slide exits the flow.
 * @property onCloseClick closing the stories.
 * @property isWaitingForVideo the clip is still loading, so the progress bar waits for it.
 * @property isInForeground the screen is resumed; while it is not, the bar waits like the clip does.
 * @property onHoldChange a press anywhere pauses the bar and the clip until released.
 * @property onSurfaceAttach the story's single video surface came up; one surface serves every slide.
 * @property onSurfaceDetach that surface is going away.
 */
@Immutable
internal data class CollectiblesStoriesUM(
    val slides: ImmutableList<CollectiblesStorySlideUM>,
    val currentIndex: Int,
    val onNextSlideClick: () -> Unit,
    val onPreviousSlideClick: () -> Unit,
    val onContinueClick: () -> Unit,
    val onCloseClick: () -> Unit,
    val onHoldChange: (Boolean) -> Unit,
    val onSurfaceAttach: (SurfaceView) -> Unit,
    val onSurfaceDetach: (SurfaceView) -> Unit,
    val isWaitingForVideo: Boolean = false,
    val isInForeground: Boolean = true,
)