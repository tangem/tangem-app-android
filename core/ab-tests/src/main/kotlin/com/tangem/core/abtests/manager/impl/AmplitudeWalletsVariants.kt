package com.tangem.core.abtests.manager.impl

import android.app.Application
import com.amplitude.experiment.Experiment
import com.amplitude.experiment.ExperimentClient
import com.amplitude.experiment.ExperimentConfig
import com.amplitude.experiment.Variant
import com.tangem.core.abtests.manager.ABTestsUser
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Variants of every wallet on the device at launch, each fetched for the wallet's user id together with the analytics
 * device id. The client keeps only the last response, so the wallets are fetched one at a time and their variants are
 * kept here; it is a client of its own so the selected wallet's variants are never overwritten.
 *
 * The client tracks no exposures: its last response is one wallet's, not necessarily the one whose variant is returned,
 * so the exposure of the returned variant is tracked here.
 */
internal class AmplitudeWalletsVariants(
    private val application: Application,
    private val apiKey: String,
    private val scope: AppCoroutineScope,
    private val deviceIdSource: AmplitudeDeviceIdSource,
    private val exposureTracker: AmplitudeExposureTracker,
) {

    private lateinit var client: ExperimentClient

    private val launchUsers = CompletableDeferred<List<ABTestsUser>>()

    private val state = MutableStateFlow(WalletsVariants())

    private val exposedKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val logger = TangemLogger.withTag(TAG)

    fun init() {
        if (::client.isInitialized) return

        client = Experiment.initialize(
            application = application,
            apiKey = apiKey,
            config = ExperimentConfig
                .builder()
                .instanceName(INSTANCE_NAME)
                .automaticExposureTracking(false)
                .build(),
        )

        scope.launch {
            val users = launchUsers.await()
            // No wallets, nothing to fetch: completing at once spares the startup the wait for the device id
            if (users.isNotEmpty()) {
                val deviceId = deviceIdSource.await()
                users.forEach { user ->
                    val variants = fetch(user, deviceId)
                    state.update { it.copy(variants = it.variants + listOf(variants)) }
                }
            }
            state.update { it.copy(isComplete = true) }
        }
    }

    fun setLaunchUsers(users: List<ABTestsUser>) {
        launchUsers.complete(users)
    }

    suspend fun getValue(key: String, defaultValue: String): String {
        if (!::client.isInitialized) return defaultValue

        val variants = withTimeoutOrNull(FETCH_AWAIT_TIMEOUT_MILLIS) {
            state.first { it.isComplete || it.findNonDefault(key, defaultValue) != null }
        } ?: state.value
        return resolve(variants, key, defaultValue)
    }

    fun getCachedValue(key: String, defaultValue: String): String {
        if (!::client.isInitialized) return defaultValue
        return resolve(state.value, key, defaultValue)
    }

    private fun resolve(variants: WalletsVariants, key: String, defaultValue: String): String {
        // Until every wallet is fetched a default may still turn out to be another's treatment: the device is left out
        // of the experiment rather than counted in the wrong arm
        val variant = variants.findNonDefault(key, defaultValue)
            ?: variants.findAssigned(key).takeIf { variants.isComplete }
            ?: return defaultValue

        if (exposedKeys.add(key)) {
            exposureTracker.track(flagKey = key, variant = variant.value, experimentKey = variant.expKey)
        }
        return variant.value ?: defaultValue
    }

    private fun fetch(user: ABTestsUser, deviceId: String?): Map<String, Variant> = try {
        client.fetch(user.toExperimentUser(deviceId)).get()
        client.all()
    } catch (exception: Exception) {
        logger.e("Failed to fetch the variants of a launch wallet", exception)
        emptyMap()
    }

    private data class WalletsVariants(
        val variants: List<Map<String, Variant>> = emptyList(),
        val isComplete: Boolean = false,
    ) {

        fun findNonDefault(key: String, defaultValue: String): Variant? = findAssigned(key) { it.value != defaultValue }

        // Amplitude's default variant ("off") means the wallet is not in the experiment at all
        fun findAssigned(key: String, predicate: (Variant) -> Boolean = { true }): Variant? =
            variants.firstNotNullOfOrNull { wallet ->
                wallet[key]?.takeIf { it.value != null && !it.isDefaultVariant() && predicate(it) }
            }
    }

    private companion object {
        const val TAG = "AmplitudeWalletsVariants"
        const val INSTANCE_NAME = "tangem_wallets"
        const val FETCH_AWAIT_TIMEOUT_MILLIS = 3_000L
    }
}