package com.tangem.tap.common.shop

import android.content.ComponentName
import android.content.Context
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession
import androidx.core.net.toUri
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.tap.common.url.createCustomTabsIntent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * Opens the shop in a Custom Tab of the default browser and reports whether its page has loaded. The shop keeps
 * promo codes in the cookies of that browser, and the next opening without a session goes to the default browser too.
 */
@Singleton
internal class ShopCustomTabLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val foregroundActivityProvider: ForegroundActivityProvider,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private val mutex = Mutex()
    private var trackedTab: TrackedTab? = null

    /**
     * @return `false` with nothing opened if the default browser can't report the page load; `true` without opening
     * anything while another opening still waits for the browser, so a double tap doesn't open two tabs
     */
    suspend fun launch(url: String, onResult: (ShopPageLoadResult) -> Unit): Boolean {
        if (!mutex.tryLock()) {
            TangemLogger.i("The shop is already being opened")
            return true
        }

        return try {
            launchExclusively(url = url, onResult = onResult)
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun launchExclusively(url: String, onResult: (ShopPageLoadResult) -> Unit): Boolean {
        return withContext(dispatchers.mainImmediate) {
            trackedTab?.let { previousTab ->
                TangemLogger.i("A new shop opening replaces the wait for the previous one")
                previousTab.dispose()
            }

            val packageName = CustomTabsClient.getPackageName(context, null)
            if (packageName == null || packageName !in TRACKED_BROWSER_PACKAGES) {
                TangemLogger.i("The shop page load isn't tracked in the default browser $packageName")
                return@withContext false
            }

            val tab = TrackedTab(onResult).also { trackedTab = it }
            var isLaunched = false
            try {
                isLaunched = launchTracked(tab = tab, packageName = packageName, url = url)
            } finally {
                if (!isLaunched) tab.dispose()
            }
            isLaunched
        }
    }

    private suspend fun launchTracked(tab: TrackedTab, packageName: String, url: String): Boolean {
        val session = withTimeoutOrNull(BIND_TIMEOUT) { tab.connect(packageName) }
        if (session == null) {
            TangemLogger.i("No Custom Tabs session with $packageName")
            return false
        }

        val activity = foregroundActivityProvider.foregroundActivity
        if (activity == null) {
            TangemLogger.i("No activity to open the shop from")
            return false
        }

        return runCatching {
            createCustomTabsIntent(activity, session).launchUrl(activity, url.toUri())
        }.onFailure {
            TangemLogger.e("Failed to open the shop in $packageName", it)
        }.isSuccess
    }

    private inner class TrackedTab(
        private val onResult: (ShopPageLoadResult) -> Unit,
    ) : CustomTabsServiceConnection() {

        private val client = CompletableDeferred<CustomTabsClient>()
        private val pageLoadCallback = ShopPageLoadCallback(onResult = ::finish)
        private var isBindRequested = false

        suspend fun connect(packageName: String): CustomTabsSession? {
            isBindRequested = true
            val isBound = runCatching {
                CustomTabsClient.bindCustomTabsServicePreservePriority(context, packageName, this)
            }.onFailure {
                TangemLogger.e("Failed to bind to $packageName", it)
            }.getOrDefault(false)
            if (!isBound) return null
            return client.await().newSession(pageLoadCallback)
        }

        override fun onCustomTabsServiceConnected(name: ComponentName, client: CustomTabsClient) {
            this.client.complete(client)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            finish(ShopPageLoadResult.LeftBeforeLoad)
        }

        fun dispose() {
            if (trackedTab === this) trackedTab = null
            if (!isBindRequested) return
            isBindRequested = false
            runCatching { context.unbindService(this) }
        }

        private fun finish(result: ShopPageLoadResult) {
            if (trackedTab !== this) return
            dispose()
            onResult(result)
        }
    }

    private companion object {
        val BIND_TIMEOUT = 1.seconds

        // A browser that reports its offline error page as a finished load would drop codes the shop never got;
        // Chrome reports the failure first
        val TRACKED_BROWSER_PACKAGES = setOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.chrome.canary",
        )
    }
}