package com.tangem.features.feed.components.v2

import com.tangem.features.feed.nav.FeedTabId

/** A section the hub was asked to show from outside, with the entry point reported for it, if any. */
internal data class FeedTabRequest(
    val id: FeedTabId,
    val source: String? = null,
    val shouldCollapseTopBlocks: Boolean = false,
)