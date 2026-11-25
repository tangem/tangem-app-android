package com.tangem.features.collectibles.impl.stories.video

/** The story's clips, one per slide in slide order. */
@Deprecated(
    message = "A stopgap for the Packs story. Its clips move to the stories-v2 content on tangem tech once the " +
        "stories contract has per-slide actions, next/close targets and a hold end behaviour.",
)
internal object CollectiblesStoriesVideos {

    private const val BASE_URL = "https://s3.eu-central-1.amazonaws.com/tangem.api/packs/stories"

    val urls: List<String> = (1..5).map { number -> "$BASE_URL/stories_onboarding_slide_$number.mp4" }
}