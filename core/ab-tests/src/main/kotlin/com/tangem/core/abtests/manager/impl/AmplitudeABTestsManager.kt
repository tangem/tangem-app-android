package com.tangem.core.abtests.manager.impl

import android.app.Application
import com.amplitude.experiment.Experiment
import com.amplitude.experiment.ExperimentClient
import com.amplitude.experiment.ExperimentConfig
import com.amplitude.experiment.ExperimentUser
import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.abtests.manager.ABTestsUser
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class AmplitudeABTestsManager(
    val application: Application,
    val apiKey: String,
    val scope: AppCoroutineScope,
    private val deviceVariants: AmplitudeDeviceVariants,
    private val walletsVariants: AmplitudeWalletsVariants,
) : ABTestsManager {

    private lateinit var client: ExperimentClient

    private val variantsFetched = CompletableDeferred<Unit>()

    private val userState = MutableStateFlow(UserState())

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

        // The client keeps the variants of whichever response comes last, so one coroutine fetches one at a time
        scope.launch {
            fetchLaunchVariants()
            userState.collect { (requestedUser, fetchedUserId) ->
                if (requestedUser != null && fetchedUserId == null) fetchVariants(requestedUser)
            }
        }

        deviceVariants.init()
        walletsVariants.init()
    }

    override fun setUserProperties(userId: String?, batch: String?, productType: String?, firmware: String?) {
        val user = experimentUser(userId = userId, batch = batch, productType = productType, firmware = firmware)

        // The tracking context is set several times in a row for the same wallet
        userState.update { state -> if (state.requestedUser == user) state else UserState(requestedUser = user) }
    }

    // No fetch here: the analytics SDK clears its user id asynchronously, so a fetch could still go out for the
    // removed wallet. Variants are fetched again once the next wallet sets its user.
    override fun removeUserProperties() {
        userState.value = UserState()
        client.setUser(ExperimentUser())
    }

    override suspend fun getValue(key: String, defaultValue: String, target: ABTestTarget): String = when (target) {
        ABTestTarget.SelectedWallet -> getSelectedWalletValue(key, defaultValue)
        ABTestTarget.AnyWallet -> walletsVariants.getValue(key, defaultValue)
        ABTestTarget.Device -> deviceVariants.getValue(key, defaultValue)
    }

    private suspend fun getSelectedWalletValue(key: String, defaultValue: String): String {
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

    override fun getCachedValue(key: String, defaultValue: String, target: ABTestTarget): String = when (target) {
        ABTestTarget.SelectedWallet -> getCachedValue(key) ?: defaultValue
        ABTestTarget.AnyWallet -> walletsVariants.getCachedValue(key, defaultValue)
        ABTestTarget.Device -> deviceVariants.getCachedValue(key, defaultValue)
    }

    override fun hasFetchedVariants(userId: String): Boolean = userState.value.fetchedUserId == userId

    override fun setLaunchWallets(users: List<ABTestsUser>) {
        walletsVariants.setLaunchUsers(users)
    }

    private fun fetchLaunchVariants() {
        try {
            client.fetch().get()
            logAllVariants(client.all())
        } catch (exception: Exception) {
            logger.e("Failed to fetch AB test variants", exception)
        } finally {
            variantsFetched.complete(Unit)
        }
    }

    private fun fetchVariants(user: ExperimentUser) {
        try {
            client.fetch(user).get()
            logAllVariants(client.all())
            userState.update { state ->
                if (state.requestedUser == user) state.copy(fetchedUserId = user.userId) else state
            }
        } catch (exception: Exception) {
            logger.e("Failed to fetch AB test variants for the user", exception)
        }
    }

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

    /** [fetchedUserId] is set only once the variants on the device are the response for [requestedUser]. */
    private data class UserState(val requestedUser: ExperimentUser? = null, val fetchedUserId: String? = null)

    private companion object {
        const val TAG = "AmplitudeABTestsManager"
        const val FETCH_AWAIT_TIMEOUT_MILLIS = 3_000L
    }
}