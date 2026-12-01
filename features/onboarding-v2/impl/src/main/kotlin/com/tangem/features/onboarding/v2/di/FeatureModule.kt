package com.tangem.features.onboarding.v2.di

import android.content.Context
import androidx.credentials.CredentialManager
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.features.onboarding.v2.DefaultOnboardingV2FeatureToggles
import com.tangem.features.onboarding.v2.OnboardingV2FeatureToggles
import com.tangem.features.onboarding.v2.addresssync.AddressSyncAvailability
import com.tangem.features.onboarding.v2.addresssync.DefaultAddressSyncAvailability
import com.tangem.features.onboarding.v2.multiwallet.impl.common.AccessCodePasswordSaver
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface FeatureModule {

    @Singleton
    @Binds
    fun provideFeatureToggles(featureToggles: DefaultOnboardingV2FeatureToggles): OnboardingV2FeatureToggles

    @Singleton
    @Binds
    fun bindAddressSyncAvailability(availability: DefaultAddressSyncAvailability): AddressSyncAvailability

    companion object {

        @Provides
        @Singleton
        fun provideAccessCodePasswordSaver(
            @ApplicationContext context: Context,
            foregroundActivityProvider: ForegroundActivityProvider,
            dispatchers: CoroutineDispatcherProvider,
        ): AccessCodePasswordSaver {
            return AccessCodePasswordSaver(
                credentialManager = CredentialManager.create(context),
                foregroundActivityProvider = foregroundActivityProvider,
                dispatchers = dispatchers,
            )
        }
    }
}