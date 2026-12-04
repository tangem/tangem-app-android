package com.tangem.features.feed.ui.v2.state

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.tangem.core.media.VideoSurfaceState
import com.tangem.core.ui.extensions.TextReference

/**
 * A feed block drawn as a looping clip with two lines over it.
 *
 * @property poster shown until the first frame, and instead of the clip while [video] is null
 * @property video the playing clip, or null while it must not play
 */
@Immutable
internal data class FeedVideoBannerUM(
    val caption: TextReference,
    val message: TextReference,
    @DrawableRes val poster: Int,
    val video: VideoSurfaceState?,
    val onClick: () -> Unit,
)