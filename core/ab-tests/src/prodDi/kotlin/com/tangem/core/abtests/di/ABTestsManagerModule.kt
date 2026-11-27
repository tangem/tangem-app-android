package com.tangem.core.abtests.di

import android.app.Application
import com.amplitude.analytics.connector.AnalyticsConnector
import com.amplitude.experiment.ExperimentConfig
import com.tangem.core.abtests.ABTestsConfig
import com.tangem.core.abtests.BuildConfig
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.abtests.manager.impl.AmplitudeABTestsManager
import com.tangem.core.abtests.manager.impl.AmplitudeDeviceIdSource
import com.tangem.core.abtests.manager.impl.AmplitudeDeviceVariants
import com.tangem.core.abtests.manager.impl.AmplitudeExposureTracker
import com.tangem.core.abtests.manager.impl.AmplitudeWalletsVariants
import com.tangem.core.abtests.manager.impl.StubABTestsManager
import com.tangem.utils.coroutines.AppCoroutineScope
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object ABTestsManagerModule {

    @Provides
    @Singleton
    fun provideABTestsManager(
        application: Application,
        abTestsConfig: ABTestsConfig,
        appScope: AppCoroutineScope,
    ): ABTestsManager {
        if (!BuildConfig.AB_TESTS_ENABLED) return StubABTestsManager()

        val apiKey = if (BuildConfig.TESTER_MENU_ENABLED) {
            requireNotNull(abTestsConfig.amplitudeApiKeyDev) {
                "Amplitude api key not found in ${BuildConfig.BUILD_TYPE}"
            }
        } else {
            abTestsConfig.amplitudeApiKey
        }
        // The connector of the analytics SDK instance the main experiment client is bound to
        val analyticsConnector = AnalyticsConnector.getInstance(ExperimentConfig.Defaults.INSTANCE_NAME)
        val deviceIdSource = AmplitudeDeviceIdSource(analyticsConnector.identityStore)
        val exposureTracker = AmplitudeExposureTracker(analyticsConnector.eventBridge)

        return AmplitudeABTestsManager(
            application = application,
            apiKey = apiKey,
            scope = appScope,
            deviceVariants = AmplitudeDeviceVariants(
                application = application,
                apiKey = apiKey,
                scope = appScope,
                deviceIdSource = deviceIdSource,
                exposureTrackingProvider = exposureTracker,
            ),
            walletsVariants = AmplitudeWalletsVariants(
                application = application,
                apiKey = apiKey,
                scope = appScope,
                deviceIdSource = deviceIdSource,
                exposureTracker = exposureTracker,
            ),
        )
    }
}