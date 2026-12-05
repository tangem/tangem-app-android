package com.tangem.features.earn.impl.picker

import com.tangem.core.media.VideoFrameSize

internal data class EarnPickerHeroClip(val url: String, val frameSize: VideoFrameSize)

internal object EarnPickerHeroVideo {

    // TODO: remove with AND_20504_EARN_PRODUCT_HERO_VIDEOS_ENABLED: each product brings its own clip then
    val COMMON: EarnPickerHeroClip = EarnPickerHeroClip(
        url = "https://s3.eu-central-1.amazonaws.com/tangem.api/stories/assets/" +
            "hf-20260819-122837-8c76fe44-bd87-4241-b7bf-150f9f50fb45-compressed-1794559392823-5f362bca23ae.mp4",
        // Must match the file: a file of another size is only logged
        frameSize = VideoFrameSize(width = 720, height = 1280),
    )

    val PRODUCT_FRAME_SIZE: VideoFrameSize = VideoFrameSize(width = 1080, height = 1920)

    const val DIAGNOSTICS_SUBJECT: String = "Earn picker hero video"
}