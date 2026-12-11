package com.tangem.tap.data

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.tangem.Log
import com.tangem.TangemSdk
import com.tangem.common.CardFilter
import com.tangem.common.authentication.AuthenticationManager
import com.tangem.common.card.FirmwareVersion
import com.tangem.common.core.Config
import com.tangem.common.json.MoshiJsonConverter
import com.tangem.common.services.secure.SecureStorage
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.analytics.models.ExceptionAnalyticsEvent
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.crypto.bip39.Wordlist
import com.tangem.data.card.sdk.CardSdkOwner
import com.tangem.data.card.sdk.CardSdkProvider
import com.tangem.domain.models.scan.isRing
import com.tangem.operations.attestation.api.TangemApiService
import com.tangem.operations.backup.BackupRepo
import com.tangem.operations.backup.BackupService
import com.tangem.sdk.api.BackupServiceProvider
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.sdk.api.analytics.CardSdkAnalyticsSender
import com.tangem.sdk.api.experiments.SimpleRestoreExperiments
import com.tangem.sdk.api.featuretoggles.CardSdkFeatureToggles
import com.tangem.sdk.AndroidStringLocator
import com.tangem.sdk.CardSdkFeatureToggles as SdkFeatureToggles
import com.tangem.sdk.DefaultSessionViewDelegate
import com.tangem.sdk.extensions.*
import com.tangem.sdk.nfc.AndroidNfcAvailabilityProvider
import com.tangem.sdk.nfc.NfcManager
import com.tangem.sdk.passwordmanager.AccessCodePasswordSaver
import com.tangem.sdk.storage.create
import com.tangem.tap.domain.walletregistration.withBackupColdWalletRegistration
import com.tangem.tap.routing.utils.CardSdkSupportChatRouter
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Lazy
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementation of CardSDK instance provider
 *
[REDACTED_AUTHOR]
 */
@Suppress("LongParameterList")
@Singleton
internal class DefaultCardSdkProvider @Inject constructor(
    private val analyticsExceptionHandler: AnalyticsExceptionHandler,
    private val dispatchers: CoroutineDispatcherProvider,
    private val tangemApiService: TangemApiService,
    private val tangemSdkManager: Lazy<TangemSdkManager>,
    private val foregroundActivityProvider: ForegroundActivityProvider,
    private val cardSdkFeatureToggles: CardSdkFeatureToggles,
    private val simpleRestoreExperiments: SimpleRestoreExperiments,
    private val cardSdkSupportChatRouter: CardSdkSupportChatRouter,
    private val cardSdkAnalyticsSender: CardSdkAnalyticsSender,
) : CardSdkProvider, CardSdkOwner, BackupServiceProvider {

    private val observer = Observer()

    private var holder: Holder? = null

    override val sdk: TangemSdk
        get() = holder?.sdk ?: registerWithForegroundActivity().sdk

    override val sdkOrNull: TangemSdk?
        get() = holder?.sdk

    override val backupService: BackupService
        get() = (holder ?: registerWithForegroundActivity()).backupService

    val accessCodePasswordSaver: AccessCodePasswordSaver
        get() = (holder ?: registerWithForegroundActivity()).accessCodePasswordSaver

    override fun register(activity: FragmentActivity) = runBlocking(dispatchers.mainImmediate) {
        if (activity.isDestroyed || activity.isFinishing || activity.isChangingConfigurations) {
            val message = "Tangem SDK owner registration skipped: activity is destroyed or finishing"
            analyticsExceptionHandler.sendException(
                ExceptionAnalyticsEvent(
                    exception = IllegalStateException(message),
                    params = errorParams,
                ),
            )
            Log.info { message }
            return@runBlocking
        }

        if (holder != null) {
            unsubscribeAndCleanup()
        }

        initialize(activity)

        activity.lifecycle.addObserver(observer)

        Log.info { "Tangem SDK owner registered" }
    }

    private fun registerWithForegroundActivity(): Holder = runBlocking(dispatchers.mainImmediate) {
        val warning = "Tangem SDK holder is null, trying to recreate it with foreground activity"
        analyticsExceptionHandler.sendException(
            ExceptionAnalyticsEvent(
                exception = IllegalStateException(warning),
                params = errorParams,
            ),
        )
        Log.warning { warning }

        val activity = foregroundActivityProvider.foregroundActivity

        if (activity == null) {
            val error = "Tangem SDK holder is null and foreground activity is null"
            analyticsExceptionHandler.sendException(
                ExceptionAnalyticsEvent(
                    exception = IllegalStateException(error),
                    params = errorParams,
                ),
            )
            Log.error { error }
            error(error)
        }

        register(activity)

        val newHolder = holder

        if (newHolder == null) {
            val error = "Tangem SDK is null after re-registering with foreground activity"
            analyticsExceptionHandler.sendException(
                ExceptionAnalyticsEvent(
                    exception = IllegalStateException(error),
                    params = errorParams,
                ),
            )
            Log.error { error }
            error(error)
        }

        return@runBlocking newHolder
    }

    private fun initialize(activity: FragmentActivity) {
        val config = createConfig()
        val secureStorage = SecureStorage.create(activity)
        val nfcManager = TangemSdk.initNfcManager(activity)
        val authenticationManager = TangemSdk.initAuthenticationManager(activity)
        val keystoreManager = TangemSdk.initKeystoreManager(authenticationManager, secureStorage)

        val viewDelegate = DefaultSessionViewDelegate(
            nfcManager = nfcManager,
            activity = activity,
            featureToggles = SdkFeatureToggles(
                isNewUserCodeUiEnabled = cardSdkFeatureToggles.isNewUserCodeFlowsEnabled,
                isAccessCodeEdgeSpacesEnabled = cardSdkFeatureToggles.isAccessCodeEdgeSpacesEnabled,
                isAccessCodeScreensEnabled = { simpleRestoreExperiments.isAccessCodeScreensEnabled },
                isForgotAccessCodeEnabled = { simpleRestoreExperiments.isForgotAccessCodeEnabled },
            ),
            onSupportRequested = cardSdkSupportChatRouter::request,
            onAnalyticsEvent = cardSdkAnalyticsSender::send,
        )
        viewDelegate.sdkConfig = config

        val androidNfcAvailabilityProvider = AndroidNfcAvailabilityProvider(activity)
        val sdk = TangemSdk(
            reader = nfcManager.reader,
            viewDelegate = viewDelegate,
            nfcAvailabilityProvider = androidNfcAvailabilityProvider,
            secureStorage = secureStorage,
            authenticationManager = authenticationManager,
            keystoreManager = keystoreManager,
            wordlist = Wordlist.getWordlist(),
            tangemApiService = tangemApiService,
            config = config,
        )

        holder = Holder(
            activity = activity,
            nfcManager = nfcManager,
            authenticationManager = authenticationManager,
            sdk = sdk,
        )

        Log.info { "Tangem SDK initialized" }
    }

    private fun unsubscribeAndCleanup() {
        val currentHolder = holder

        if (currentHolder == null) {
            Log.info { "Tangem SDK already unsubscribed and cleaned up" }
            return
        }

        with(currentHolder) {
            nfcManager.unsubscribe(activity)
            authenticationManager.unsubscribe(activity)

            activity.lifecycle.removeObserver(observer)
        }

        holder = null

        Log.info { "Tangem SDK unsubscribed and cleaned up" }
    }

    inner class Observer : DefaultLifecycleObserver {

        override fun onDestroy(owner: LifecycleOwner) {
            Log.info { "Tangem SDK owner destroyed" }

            unsubscribeAndCleanup()
        }
    }

    private inner class Holder(
        val activity: FragmentActivity,
        val sdk: TangemSdk,
        val nfcManager: NfcManager,
        val authenticationManager: AuthenticationManager,
    ) {

        // Waits for the card to leave the phone before the sheet: a card left there opens another app on top of it
        val accessCodePasswordSaver: AccessCodePasswordSaver by lazy { AccessCodePasswordSaver(activity, nfcManager) }

        // Built on the SDK's secure storage: BackupService.init would create a second one over the same files
        val backupService: BackupService by lazy {
            BackupService(
                sdk = sdk,
                repo = BackupRepo(storage = sdk.secureStorage, jsonConverter = MoshiJsonConverter.INSTANCE),
                stringsLocator = AndroidStringLocator(activity),
                primaryCardRunnableDecorator = { primaryCard, finalization ->
                    tangemSdkManager.get().withBackupColdWalletRegistration(primaryCard, finalization)
                },
            )
        }
    }

    private fun createConfig(): Config {
        return Config(
            linkedTerminal = true,
            filter = CardFilter(
                allowedCardTypes = FirmwareVersion.FirmwareType.entries.toList(),
                maxFirmwareVersion = FirmwareVersion.v8,
                batchIdFilter = CardFilter.Companion.ItemFilter.Deny(
                    items = setOf("0027", "0030", "0031", "0035"),
                ),
            ),
            isRingBatchId = ::isRing,
        )
    }

    private companion object {

        val errorParams = mapOf(
            "Category" to "Tangem SDK",
            "Event" to "Warning",
        )
    }
}