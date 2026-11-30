package com.tangem.core.navigation.url

interface TrackedUrlOpener {

    /**
     * Opens [url] in a browser tab and reports to [onPageLoadResult] whether the page loaded.
     *
     * @return `false` with nothing opened if the browser can't report the page load
     */
    suspend fun open(url: String, onPageLoadResult: (PageLoadResult) -> Unit): Boolean

    enum class PageLoadResult { Loaded, LeftBeforeLoad }
}