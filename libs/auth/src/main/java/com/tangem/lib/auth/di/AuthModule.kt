package com.tangem.lib.auth.di

import android.content.Context
import android.os.SystemClock
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.analytics.api.PerformanceTracer
import com.tangem.core.analytics.models.ExceptionAnalyticsEvent
import com.squareup.moshi.Moshi
import com.tangem.common.services.secure.SecureStorage
import com.tangem.lib.auth.api.AuthApi
import com.tangem.lib.auth.api.config.Auth
import com.tangem.lib.auth.api.config.AuthServiceConfig
import com.tangem.core.remote.ApiSerialization
import com.tangem.core.remote.RetrofitApiSpec
import com.tangem.core.remote.RetrofitFactory
import com.tangem.core.remote.auth.SessionAuthInstaller
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.core.remote.build
import com.tangem.core.remote.config.ApiConfig
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.moshi.NetworkMoshi
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.lib.auth.DefaultAuthFeatureToggles
import com.tangem.lib.auth.attestation.AttestationProvider
import com.tangem.lib.auth.clock.ServerClock
import com.tangem.lib.auth.devicekey.DeviceKeyManager
import com.tangem.lib.auth.devicekey.internal.AndroidStrongBoxKeyDetector
import com.tangem.lib.auth.devicekey.internal.DefaultDeviceKeyManager
import com.tangem.lib.auth.devicekey.internal.DisabledDeviceKeyManager
import com.tangem.lib.auth.dpop.DpopProofFactory
import com.tangem.lib.auth.dpop.internal.DefaultDpopProofFactory
import com.tangem.lib.auth.http.DefaultSessionAuthInstaller
import com.tangem.lib.auth.http.DpopAuthorizationInterceptor
import com.tangem.lib.auth.http.SessionAuthenticator
import com.tangem.lib.auth.http.StaleWalletLinkCleaner
import com.tangem.lib.auth.http.ServerClockSyncInterceptor
import com.tangem.lib.auth.nonce.AuthNonceDecryptor
import com.tangem.lib.auth.nonce.internal.DefaultAuthNonceDecryptor
import com.tangem.lib.auth.nonce.internal.DisabledAuthNonceDecryptor
import com.tangem.lib.auth.session.DeviceRegistrar
import com.tangem.lib.auth.session.SessionTokenRefresher
import com.tangem.lib.auth.session.SessionTokensStore
import com.tangem.lib.auth.performance.TracingNonceRequestTracker
import com.tangem.lib.auth.performance.NonceRequestTracker
import com.tangem.lib.auth.performance.TimeoutReportingNonceRequestTracker
import com.tangem.lib.auth.session.WalletNotAuthorizedErrorParser
import com.tangem.lib.auth.session.WalletRegistrar
import com.tangem.lib.auth.session.internal.AuthErrorConverter
import com.tangem.lib.auth.session.internal.DefaultDeviceRegistrar
import com.tangem.lib.auth.session.internal.DefaultSessionTokenRefresher
import com.tangem.lib.auth.session.internal.DefaultSessionTokensStore
import com.tangem.lib.auth.session.internal.DefaultWalletRegistrar
import com.tangem.lib.auth.session.internal.DisabledSessionTokensStore
import com.tangem.lib.auth.session.internal.WalletRegistrationLocks
import com.tangem.lib.auth.session.internal.SignedRequestPayload
import com.tangem.sdk.storage.AndroidSecureStorageV2
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.StringKey
import kotlinx.datetime.Clock
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds
import java.security.KeyStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object AuthModule {

    private val NONCE_REQUEST_TIMEOUT = 5.seconds

    private val NetworkFeatureToggles.serialization: ApiSerialization
        get() = if (isKotlinxSerializationEnabled) ApiSerialization.KOTLINX else ApiSerialization.MOSHI

    @Provides
    @IntoMap
    @StringKey(Auth.KEY)
    fun provideAuthConfig(): ApiConfig {
        return Auth()
    }

    @Provides
    @Singleton
    fun provideAuthApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): AuthApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = Auth.ID,
                shouldApplyTimeoutAnnotations = false,
                // Per-method annotations (`@RequiresDpopProof`, `@RequiresSessionAuth`) gate the hooks
                // installed here. `/refresh` carries `@RequiresDpopProof` only, so the Authenticator
                // skips it on 401 — no recursion into the refresher's mutex. Future session-protected
                // endpoints (e.g. /wallet) will carry `@RequiresSessionAuth` and benefit from refresh-on-401.
                shouldUseSessionAuth = true,
                shouldSaveLogs = false,
                isLoggable = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideDeviceKeyManager(
        @ApplicationContext context: Context,
        dispatchers: CoroutineDispatcherProvider,
        analyticsExceptionHandler: AnalyticsExceptionHandler,
    ): DeviceKeyManager {
        return runCatching {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            DefaultDeviceKeyManager(
                keyStore = keyStore,
                strongBoxKeyDetector = AndroidStrongBoxKeyDetector(context.packageManager),
                dispatchers = dispatchers,
            )
        }.getOrElse { e ->
            TangemLogger.e("Failed to init AndroidKeyStore, falling back to disabled DeviceKeyManager", e)
            analyticsExceptionHandler.sendException(ExceptionAnalyticsEvent(exception = e))
            DisabledDeviceKeyManager
        }
    }

    @Provides
    @Singleton
    fun provideAuthNonceDecryptor(
        authServiceConfig: AuthServiceConfig,
        dispatchers: CoroutineDispatcherProvider,
        analyticsExceptionHandler: AnalyticsExceptionHandler,
    ): AuthNonceDecryptor {
        val authServiceKey = authServiceConfig.authServiceKey
        if (authServiceKey.isNullOrEmpty()) return DisabledAuthNonceDecryptor

        return runCatching { DefaultAuthNonceDecryptor(authServiceKey, dispatchers) }
            .getOrElse { e ->
                TangemLogger.e("Failed to create AuthNonceDecryptor", e)
                analyticsExceptionHandler.sendException(ExceptionAnalyticsEvent(exception = e))
                DisabledAuthNonceDecryptor
            }
    }

    @Provides
    @Singleton
    fun provideSessionTokensStore(
        @ApplicationContext context: Context,
        @NetworkMoshi moshi: Moshi,
        dispatchers: CoroutineDispatcherProvider,
        analyticsExceptionHandler: AnalyticsExceptionHandler,
    ): SessionTokensStore {
        return runCatching {
            val storage: SecureStorage = AndroidSecureStorageV2(
                appContext = context,
                useStrongBox = false,
                name = "tangem_session_tokens",
            )
            DefaultSessionTokensStore(storage, moshi, dispatchers)
        }.getOrElse { e ->
            TangemLogger.e("Failed to init DefaultSessionTokensStore, falling back to disabled store", e)
            analyticsExceptionHandler.sendException(ExceptionAnalyticsEvent(exception = e))
            DisabledSessionTokensStore
        }
    }

    @Provides
    @Singleton
    fun provideServerClock(featureTogglesManager: FeatureTogglesManager): ServerClock {
        return ServerClock(
            deviceClock = Clock.System,
            elapsedRealtimeMillis = SystemClock::elapsedRealtime,
            authFeatureToggles = DefaultAuthFeatureToggles(featureTogglesManager),
        )
    }

    @Provides
    @Singleton
    fun provideDpopProofFactory(
        deviceKeyManager: DeviceKeyManager,
        serverClock: ServerClock,
        dispatchers: CoroutineDispatcherProvider,
    ): DpopProofFactory {
        return DefaultDpopProofFactory(
            deviceKeyManager = deviceKeyManager,
            json = Json.Default,
            clock = serverClock,
            dispatchers = dispatchers,
        )
    }

    @Suppress("LongParameterList")
    @Provides
    @Singleton
    fun provideSessionTokenRefresher(
        authApi: AuthApi,
        store: SessionTokensStore,
        deviceKeyManager: DeviceKeyManager,
        nonceDecryptor: AuthNonceDecryptor,
        signedRequestPayload: SignedRequestPayload,
        attestationProvider: AttestationProvider,
        errorConverter: AuthErrorConverter,
        nonceRequestTracker: NonceRequestTracker,
        deviceRegistrar: Lazy<DeviceRegistrar>,
        serverClock: ServerClock,
        dispatchers: CoroutineDispatcherProvider,
    ): SessionTokenRefresher {
        return DefaultSessionTokenRefresher(
            authApi = authApi,
            store = store,
            deviceKeyManager = deviceKeyManager,
            nonceDecryptor = nonceDecryptor,
            signedRequestPayload = signedRequestPayload,
            attestationProvider = attestationProvider,
            errorConverter = errorConverter,
            nonceRequestTracker = nonceRequestTracker,
            deviceRegistrar = deviceRegistrar,
            clock = serverClock,
            dispatchers = dispatchers,
        )
    }

    @Suppress("LongParameterList")
    @Provides
    @Singleton
    fun provideDeviceRegistrar(
        authApi: AuthApi,
        store: SessionTokensStore,
        deviceKeyManager: DeviceKeyManager,
        nonceDecryptor: AuthNonceDecryptor,
        signedRequestPayload: SignedRequestPayload,
        attestationProvider: AttestationProvider,
        errorConverter: AuthErrorConverter,
        appPreferencesStore: AppPreferencesStore,
        nonceRequestTracker: NonceRequestTracker,
        sessionTokenRefresher: Lazy<SessionTokenRefresher>,
        walletRegistrar: WalletRegistrar,
        analyticsEventHandler: AnalyticsEventHandler,
        dispatchers: CoroutineDispatcherProvider,
    ): DeviceRegistrar {
        return DefaultDeviceRegistrar(
            authApi = authApi,
            store = store,
            deviceKeyManager = deviceKeyManager,
            nonceDecryptor = nonceDecryptor,
            signedRequestPayload = signedRequestPayload,
            attestationProvider = attestationProvider,
            errorConverter = errorConverter,
            appPreferencesStore = appPreferencesStore,
            nonceRequestTracker = nonceRequestTracker,
            sessionTokenRefresher = sessionTokenRefresher,
            walletRegistrar = walletRegistrar,
            analyticsEventHandler = analyticsEventHandler,
            dispatchers = dispatchers,
        )
    }

    @Suppress("LongParameterList")
    @Provides
    @Singleton
    fun provideWalletRegistrar(
        authApi: AuthApi,
        store: SessionTokensStore,
        deviceKeyManager: DeviceKeyManager,
        nonceDecryptor: AuthNonceDecryptor,
        signedRequestPayload: SignedRequestPayload,
        attestationProvider: AttestationProvider,
        errorConverter: AuthErrorConverter,
        appPreferencesStore: AppPreferencesStore,
        nonceRequestTracker: NonceRequestTracker,
        locks: WalletRegistrationLocks,
        dispatchers: CoroutineDispatcherProvider,
    ): WalletRegistrar {
        return DefaultWalletRegistrar(
            authApi = authApi,
            store = store,
            deviceKeyManager = deviceKeyManager,
            nonceDecryptor = nonceDecryptor,
            signedRequestPayload = signedRequestPayload,
            attestationProvider = attestationProvider,
            errorConverter = errorConverter,
            appPreferencesStore = appPreferencesStore,
            nonceRequestTracker = nonceRequestTracker,
            locks = locks,
            dispatchers = dispatchers,
        )
    }

    @Provides
    @Singleton
    fun provideNonceRequestTracker(
        analyticsEventHandler: AnalyticsEventHandler,
        performanceTracer: PerformanceTracer,
    ): NonceRequestTracker {
        return TimeoutReportingNonceRequestTracker(
            delegate = TracingNonceRequestTracker(performanceTracer),
            analyticsEventHandler = analyticsEventHandler,
            timeout = NONCE_REQUEST_TIMEOUT,
        )
    }

    @Provides
    fun provideSessionAuthInstaller(
        serverClock: ServerClock,
        authorizationInterceptor: Lazy<DpopAuthorizationInterceptor>,
        sessionAuthenticator: Lazy<SessionAuthenticator>,
    ): SessionAuthInstaller {
        return DefaultSessionAuthInstaller(
            serverClockSyncInterceptor = ServerClockSyncInterceptor(serverClock),
            authorizationInterceptor = authorizationInterceptor,
            sessionAuthenticator = sessionAuthenticator,
        )
    }

    @Provides
    @Singleton
    fun provideDpopAuthorizationInterceptor(
        store: SessionTokensStore,
        proofFactory: DpopProofFactory,
        refresher: Lazy<SessionTokenRefresher>,
        walletNotAuthorizedErrorParser: WalletNotAuthorizedErrorParser,
        walletRegistrar: Lazy<WalletRegistrar>,
        appScope: AppCoroutineScope,
    ): DpopAuthorizationInterceptor {
        return DpopAuthorizationInterceptor(
            store = store,
            proofFactory = proofFactory,
            refresher = refresher,
            staleWalletLinkCleaner = StaleWalletLinkCleaner(
                errorParser = walletNotAuthorizedErrorParser,
                walletRegistrar = walletRegistrar,
                appScope = appScope,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideSessionAuthenticator(
        refresher: SessionTokenRefresher,
        proofFactory: DpopProofFactory,
    ): SessionAuthenticator {
        return SessionAuthenticator(refresher, proofFactory)
    }
}