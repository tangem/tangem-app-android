package com.tangem.core.abtests.manager.impl

import android.app.Application
import com.amplitude.experiment.Experiment
import com.amplitude.experiment.ExperimentClient
import com.amplitude.experiment.ExperimentConfig
import com.amplitude.experiment.ExposureTrackingProvider
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Variants fetched for the analytics device id alone, so they stay the same whichever wallet is selected. A client of
 * its own keeps them apart from the selected wallet's variants.
 */
internal class AmplitudeDeviceVariants(
    private val application: Application,
    private val apiKey: String,
    private val scope: AppCoroutineScope,
    private val deviceIdSource: AmplitudeDeviceIdSource,
    private val exposureTrackingProvider: ExposureTrackingProvider,
) {

    private lateinit var client: ExperimentClient

    private val variantsFetched = CompletableDeferred<Unit>()

    private val logger = TangemLogger.withTag(TAG)

    fun init() {
        if (::client.isInitialized) return

        client = Experiment.initialize(
            application = application,
            apiKey = apiKey,
            config = ExperimentConfig
                .builder()
                .instanceName(INSTANCE_NAME)
                .exposureTrackingProvider(exposureTrackingProvider)
                .build(),
        )

        scope.launch {
            val deviceId = deviceIdSource.await()
            if (deviceId == null) {
                logger.e("No analytics device id, the device variants of the previous launch stay")
            } else {
                fetch(deviceId)
            }
            variantsFetched.complete(Unit)
        }
    }

    suspend fun getValue(key: String, defaultValue: String): String {
        if (!::client.isInitialized) return defaultValue
        withTimeoutOrNull(FETCH_AWAIT_TIMEOUT_MILLIS) { variantsFetched.await() }
        return client.variant(key).value ?: defaultValue
    }

    fun getCachedValue(key: String, defaultValue: String): String {
        if (!::client.isInitialized || !variantsFetched.isCompleted) return defaultValue
        return client.variant(key).value ?: defaultValue
    }

    private fun fetch(deviceId: String) {
        try {
            val user = experimentUser(
                userId = null,
                batch = null,
                productType = null,
                firmware = null,
                deviceId = deviceId,
            )
            client.fetch(user).get()
            logger.i("Fetched ${client.all().size} device variants")
        } catch (exception: Exception) {
            logger.e("Failed to fetch device variants", exception)
        }
    }

    private companion object {
        const val TAG = "AmplitudeDeviceVariants"
        const val INSTANCE_NAME = "tangem_device"
        const val FETCH_AWAIT_TIMEOUT_MILLIS = 3_000L
    }
}