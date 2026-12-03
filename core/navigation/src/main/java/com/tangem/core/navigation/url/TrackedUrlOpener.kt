package com.tangem.core.navigation.url

interface TrackedUrlOpener {

    /**
     * Opens [url] in a browser tab and reports to [onPageLoadResult], at most once, whether the page loaded. No result
     * comes if the load never settles or a newer [open] call replaces this one.
     *
     * @return `false` with nothing opened if the page can't be opened with its load tracked
     */
    suspend fun open(url: String, onPageLoadResult: (PageLoadResult) -> Unit): Boolean

    enum class PageLoadResult { Loaded, LeftBeforeLoad }
}