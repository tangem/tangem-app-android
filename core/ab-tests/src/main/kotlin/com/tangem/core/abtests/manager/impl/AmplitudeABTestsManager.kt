package com.tangem.core.abtests.manager.impl

import android.app.Application
import com.amplitude.experiment.Experiment
import com.amplitude.experiment.ExperimentClient
import com.amplitude.experiment.ExperimentConfig
import com.amplitude.experiment.ExperimentUser
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

internal class AmplitudeABTestsManager(
    val application: Application,
    val apiKey: String,
    val scope: AppCoroutineScope,
) : ABTestsManager {

    private lateinit var client: ExperimentClient

    private val variantsFetched = CompletableDeferred<Unit>()

    // The client keeps the variants of whichever response comes last, so fetches go one at a time
    private val fetchMutex = Mutex()

    private val userLock = Any()
    private var requestedUser: ExperimentUser? = null

    @Volatile
    private var fetchedUserId: String? = null

    private val logger = TangemLogger.withTag(TAG)

    override fun init() {
        if (::client.isInitialized) {
            logger.w("AB Tests manager already initialized, skipping")
            return
        }

        client = Experiment.initializeWithAmplitudeAnalytics(
            application = application,
            apiKey = apiKey,
            // Fetches are explicit: on a cold start the automatic one fires together with the fetch below, as soon as
            // the analytics SDK sets the device id, and both request variants for the same anonymous user
            config = ExperimentConfig
                .builder()
                .automaticFetchOnAmplitudeIdentityChange(false)
                .build(),
        )

        scope.launch {
            fetchMutex.withLock {
                try {
                    client.fetch().get()
                    val allVariants = client.all()
                    logAllVariants(allVariants)
                } catch (exception: Exception) {
                    logger.e("Failed to fetch AB test variants", exception)
                } finally {
                    variantsFetched.complete(Unit)
                }
            }
        }
    }

    override fun setUserProperties(userId: String?, batch: String?, productType: String?, firmware: String?) {
        val userProperties = mutableMapOf<String, Any>()
        batch?.let { userProperties[AnalyticsParam.BATCH] = it }
        productType?.let { userProperties[AnalyticsParam.PRODUCT_TYPE] = it }
        firmware?.let { userProperties[AnalyticsParam.FIRMWARE] = it }

        fetchIfUserChanged(
            ExperimentUser
                .builder()
                .userId(userId)
                .userProperties(userProperties)
                .build(),
        )
    }

    // No fetch here: the analytics SDK clears its user id asynchronously, so a fetch could still go out for the
    // removed wallet. Variants are fetched again once the next wallet sets its user.
    override fun removeUserProperties() {
        synchronized(userLock) {
            requestedUser = null
            fetchedUserId = null
        }
        client.setUser(ExperimentUser())
    }

    override suspend fun getValue(key: String, defaultValue: String): String {
        if (!::client.isInitialized) return defaultValue
        awaitVariantsFetched()
        return client.variant(key).value ?: defaultValue
    }

    override fun peekValue(key: String): String? {
        if (!::client.isInitialized) return null
        return client.all()[key]?.value
    }

    override fun peekPayload(key: String): String? {
        if (!::client.isInitialized) return null
        return client.all()[key]?.payload?.toString()
    }

    override fun getCachedValue(key: String): String? {
        if (peekValue(key) == null) return null
        return client.variant(key).value
    }

    override fun hasFetchedVariants(userId: String): Boolean = fetchedUserId == userId

    // The tracking context is set several times in a row for the same wallet
    private fun fetchIfUserChanged(user: ExperimentUser) {
        synchronized(userLock) {
            if (user == requestedUser) return
            requestedUser = user
            fetchedUserId = null
        }

        scope.launch {
            fetchMutex.withLock {
                if (!isRequested(user)) return@withLock
                try {
                    client.fetch(user).get()
                    logAllVariants(client.all())
                    synchronized(userLock) {
                        if (requestedUser == user) fetchedUserId = user.userId
                    }
                } catch (exception: Exception) {
                    logger.e("Failed to fetch AB test variants for the user", exception)
                }
            }
        }
    }

    private fun isRequested(user: ExperimentUser): Boolean = synchronized(userLock) { requestedUser == user }

    private suspend fun awaitVariantsFetched() {
        if (variantsFetched.isCompleted) return
        val completed = withTimeoutOrNull(FETCH_AWAIT_TIMEOUT_MILLIS) {
            variantsFetched.await()
        }
        if (completed == null) {
            logger.w("AB Tests variants not fetched within $FETCH_AWAIT_TIMEOUT_MILLIS ms, using default value")
            // Prevent repeated blocking on subsequent calls; fetch can still complete in background.
            variantsFetched.complete(Unit)
        }
    }

    private fun logAllVariants(allVariants: Map<String, com.amplitude.experiment.Variant>) {
        val message = buildString {
            appendLine("AB Tests: Fetched ${allVariants.size} variants")
            if (allVariants.isEmpty()) {
                append("No variants available")
            } else {
                allVariants.entries.forEachIndexed { index, (key, variant) ->
                    appendLine("[${index + 1}/${allVariants.size}] $key")
                    appendLine("  → value: ${variant.value ?: "null"}")
                    appendLine("  → key: ${variant.key ?: "null"}")
                    append("  → payload: ${variant.payload ?: "null"}")
                    if (index != allVariants.size - 1) appendLine()
                }
            }
        }

        logger.i(message)
    }

    private companion object {
        const val TAG = "AmplitudeABTestsManager"
        const val FETCH_AWAIT_TIMEOUT_MILLIS = 3_000L
    }
}