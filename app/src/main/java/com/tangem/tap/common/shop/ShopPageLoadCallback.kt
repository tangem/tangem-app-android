package com.tangem.tap.common.shop

import android.os.Bundle
import androidx.browser.customtabs.CustomTabsCallback
import com.tangem.utils.logging.TangemLogger

internal enum class ShopPageLoadResult { Loaded, LeftBeforeLoad }

/** Settles once: the shop page has loaded, or the viewer has left the tab before that */
internal class ShopPageLoadCallback(
    private val onResult: (ShopPageLoadResult) -> Unit,
) : CustomTabsCallback() {

    private var isNavigationFailed = false
    private var isSettled = false

    override fun onNavigationEvent(navigationEvent: Int, extras: Bundle?) {
        when (navigationEvent) {
            NAVIGATION_STARTED -> isNavigationFailed = false
            // Offline, Chrome follows the failure with a finished load of its own error page
            NAVIGATION_FAILED, NAVIGATION_ABORTED -> {
                isNavigationFailed = true
                if (!isSettled) TangemLogger.i("The shop page failed to load, waiting for a reload in the same tab")
            }
            NAVIGATION_FINISHED -> if (!isNavigationFailed) settle(ShopPageLoadResult.Loaded)
            TAB_HIDDEN -> settle(ShopPageLoadResult.LeftBeforeLoad)
        }
    }

    private fun settle(result: ShopPageLoadResult) {
        if (isSettled) return
        isSettled = true
        onResult(result)
    }
}