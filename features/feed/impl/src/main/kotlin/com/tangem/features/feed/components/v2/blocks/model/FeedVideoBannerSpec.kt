package com.tangem.features.feed.components.v2.blocks.model

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import com.tangem.core.ui.extensions.TextReference

/** Everything a feed block's video banner shows; the clip is a square [FeedVideoBannerController.FRAME_SIZE] master. */
internal data class FeedVideoBannerSpec(
    val caption: TextReference,
    val message: TextReference,
    @DrawableRes val poster: Int,
    @RawRes val video: Int,
    val diagnosticsSubject: String,
)