package com.tangem.features.storiesv2

/**
 * App-scoped warm-up for story assets.
 *
 * Call it the moment a story becomes known — a composition arrived, Main opened, a flow that can reach the story
 * started — and never on the tap that opens the player: by then the player must already have a local asset or at
 * least a poster.
 *
 * [prefetch] is fire-and-forget: it returns immediately, runs on an application scope, swallows failures into
 * analytics, and skips anything already warm. [awaitPrefetch] suspends until the story is downloaded and returns
 * whether it can be played: a slide whose file failed is dropped, so a story missing a later slide still plays.
 */
interface StoriesV2Prefetcher {

    fun prefetch(story: StoryV2Type)

    suspend fun awaitPrefetch(story: StoryV2Type): Boolean
}