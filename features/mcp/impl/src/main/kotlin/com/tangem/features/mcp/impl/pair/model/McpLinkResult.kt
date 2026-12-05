package com.tangem.features.mcp.impl.pair.model

internal enum class McpLinkResult {
    Linked,
    Dismissed,

    /** The link state could not be read or the sheet could not be shown, so the user is asked to try again. */
    TryLater,

    /** The wallet can never be linked, so there is nothing to retry. */
    NotSupported,
}