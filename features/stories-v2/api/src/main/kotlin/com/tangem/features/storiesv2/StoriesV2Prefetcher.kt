package com.tangem.features.storiesv2

/**
 * App-scoped warm-up for story assets.
 *
 * Call it the moment a story becomes known — a composition arrived, Main opened, a flow that can reach the story
 * started — and never on the tap that opens the player: by then the player must already have a local asset or at
 * least a poster.
 *
 * [prefetch] is fire-and-forget: it returns immediately, runs on an application scope, swallows failures into
 * analytics, and skips anything already warm. [awaitPrefetch] suspends until every file of the story is on disk and
 * returns whether it is ready to play.
 */
interface StoriesV2Prefetcher {

    fun prefetch(story: StoryV2Type)

    suspend fun awaitPrefetch(story: StoryV2Type): Boolean
}