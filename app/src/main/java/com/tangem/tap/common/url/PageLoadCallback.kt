package com.tangem.tap.common.url

import android.os.Bundle
import androidx.browser.customtabs.CustomTabsCallback
import com.tangem.core.navigation.url.TrackedUrlOpener.PageLoadResult
import com.tangem.utils.logging.TangemLogger

internal class PageLoadCallback(
    private val onResult: (PageLoadResult) -> Unit,
) : CustomTabsCallback() {

    private var isNavigationFailed = false
    private var isSettled = false

    override fun onNavigationEvent(navigationEvent: Int, extras: Bundle?) {
        when (navigationEvent) {
            NAVIGATION_STARTED -> isNavigationFailed = false
            // Offline, Chrome follows the failure with a finished load of its own error page
            NAVIGATION_FAILED, NAVIGATION_ABORTED -> {
                isNavigationFailed = true
                if (!isSettled) TangemLogger.i("The page failed to load, waiting for a reload in the same tab")
            }
            NAVIGATION_FINISHED -> if (!isNavigationFailed) settle(PageLoadResult.Loaded)
            TAB_HIDDEN -> settle(PageLoadResult.LeftBeforeLoad)
        }
    }

    private fun settle(result: PageLoadResult) {
        if (isSettled) return
        isSettled = true
        onResult(result)
    }
}