package com.tangem.tap.common.url

import android.content.ComponentName
import android.content.Context
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession
import androidx.core.net.toUri
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.core.navigation.url.TrackedUrlOpener
import com.tangem.core.navigation.url.TrackedUrlOpener.PageLoadResult
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * Tracks the load only in the default browser, the one [CustomTabsUrlOpener] opens pages in too, so both share the
 * site's cookies.
 */
@Singleton
internal class CustomTabsTrackedUrlOpener @Inject constructor(
    @ApplicationContext private val context: Context,
    private val foregroundActivityProvider: ForegroundActivityProvider,
    private val dispatchers: CoroutineDispatcherProvider,
) : TrackedUrlOpener {

    private var trackedTab: TrackedTab? = null

    override suspend fun open(url: String, onPageLoadResult: (PageLoadResult) -> Unit): Boolean {
        return withContext(dispatchers.mainImmediate) {
            trackedTab?.let { previousTab ->
                TangemLogger.i("A new tracked opening replaces the wait for the previous one")
                previousTab.dispose()
            }

            val packageName = CustomTabsClient.getPackageName(context, null)
            if (packageName == null || packageName !in TRACKED_BROWSER_PACKAGES) {
                TangemLogger.i("The page load isn't tracked in the default browser $packageName")
                return@withContext false
            }

            val tab = TrackedTab(onPageLoadResult).also { trackedTab = it }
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
            TangemLogger.i("No activity to open the tracked page from")
            return false
        }

        return runCatching {
            createCustomTabsIntent(activity, session).launchUrl(activity, url.toUri())
        }.onFailure {
            TangemLogger.e("Failed to open the tracked page in $packageName", it)
        }.isSuccess
    }

    private inner class TrackedTab(
        private val onResult: (PageLoadResult) -> Unit,
    ) : CustomTabsServiceConnection() {

        private val client = CompletableDeferred<CustomTabsClient>()
        private val pageLoadCallback = PageLoadCallback(onResult = ::finish)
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
            finish(PageLoadResult.LeftBeforeLoad)
        }

        fun dispose() {
            if (trackedTab === this) trackedTab = null
            if (!isBindRequested) return
            isBindRequested = false
            runCatching { context.unbindService(this) }
        }

        private fun finish(result: PageLoadResult) {
            if (trackedTab !== this) return
            dispose()
            onResult(result)
        }
    }

    private companion object {
        val BIND_TIMEOUT = 1.seconds

        // Only Chrome is known to report NAVIGATION_FAILED before the finished load of its offline error page
        // (see PageLoadCallback); another browser would report that page as loaded
        val TRACKED_BROWSER_PACKAGES = setOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.chrome.canary",
        )
    }
}