package com.tangem.features.hotwallet.addexistingwallet.entry

import com.arkivanov.decompose.router.stack.*
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.ShouldAskPermissionUseCase
import com.tangem.domain.hotwallet.SetAccessCodeSkippedUseCase
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.features.hotwallet.AddExistingWalletComponent
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.hotwallet.addexistingwallet.entry.routing.AddExistingWalletRoute
import com.tangem.features.hotwallet.addexistingwallet.im.port.AddExistingWalletImportComponent
import com.tangem.features.hotwallet.restorecloudbackup.RestoreCloudBackupComponent
import com.tangem.features.hotwallet.manualbackup.completed.ManualBackupCompletedComponent
import com.tangem.features.hotwallet.restoresync.HotWalletRestoreSyncer
import com.tangem.features.hotwallet.accesscode.AccessCodeComponent
import com.tangem.features.hotwallet.setupfinished.MobileWalletSetupFinishedComponent
import com.tangem.features.hotwallet.stepper.api.HotWalletStepperComponent
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacks
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class AddExistingWalletModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val shouldAskPermissionUseCase: ShouldAskPermissionUseCase,
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    private val trackingContextProxy: TrackingContextProxy,
    private val setAccessCodeSkippedUseCase: SetAccessCodeSkippedUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents,
    private val hotWalletRestoreSyncer: HotWalletRestoreSyncer,
) : Model() {

    private val params = paramsContainer.require<AddExistingWalletComponent.Params>()

    val hotWalletStepperComponentModelCallback = HotWalletStepperComponentModelCallback()
    val addExistingWalletImportModelCallbacks = AddExistingWalletImportModelCallbacks()
    val restoreCloudBackupModelCallbacks = RestoreCloudBackupModelCallbacks()
    val manualBackupCompletedModelCallbacks = ManualBackupCompletedModelCallbacks()
    val accessCodeModelCallbacks = AccessCodeModelCallbacks()
    val pushNotificationsCallbacks = PushNotificationsCallbacks()
    val mobileWalletSetupFinishedModelCallbacks = MobileWalletSetupFinishedModelCallbacks()

    val stackNavigation = StackNavigation<AddExistingWalletRoute>()
    val startRoute = when (params.mode) {
        HotWalletFeatureEntry.AddExistingWallet.Mode.RecoveryPhrase -> AddExistingWalletRoute.Import
        HotWalletFeatureEntry.AddExistingWallet.Mode.CloudRestore -> AddExistingWalletRoute.RestoreCloudBackup
    }
    val currentRoute: MutableStateFlow<AddExistingWalletRoute> = MutableStateFlow(startRoute)

    private val analyticsSource = AnalyticsParam.ScreensSources.ImportWallet

    val importAnalyticsSource: AnalyticsParam.ScreensSources = params.analyticsSource

    init {
        trackingContextProxy.addHotWalletContext()
        // After the context: interceptors run when the event is processed, so it carries Product Type only this way.
        if (params.shouldSendOnboardingStarted) {
            analyticsEventHandler.send(onboardingAnalyticsEvents.onboardingStarted())
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        trackingContextProxy.removeContext()
    }

    fun onChildBack() {
        when (currentRoute.value) {
            is AddExistingWalletRoute.Import -> router.pop()
            is AddExistingWalletRoute.RestoreCloudBackup -> router.pop()
            is AddExistingWalletRoute.BackupCompleted -> Unit
            is AddExistingWalletRoute.SetAccessCode -> Unit
            is AddExistingWalletRoute.ConfirmAccessCode -> stackNavigation.pop()
            is AddExistingWalletRoute.PushNotifications -> Unit
            is AddExistingWalletRoute.SetupFinished -> Unit
        }
    }

    private fun navigateToPushNotificationsOrNext() {
        modelScope.launch {
            val shouldRequestPush = shouldAskPermissionUseCase(PUSH_PERMISSION)
            if (shouldRequestPush) {
                stackNavigation.replaceAll(AddExistingWalletRoute.PushNotifications)
            } else {
                stackNavigation.replaceAll(AddExistingWalletRoute.SetupFinished)
            }
        }
    }

    private fun navigateToSetupFinished() {
        stackNavigation.replaceAll(AddExistingWalletRoute.SetupFinished)
    }

    private fun showSkipAccessCodeWarningDialog() {
        val userWalletId = when (val route = currentRoute.value) {
            is AddExistingWalletRoute.SetAccessCode -> route.userWalletId
            is AddExistingWalletRoute.ConfirmAccessCode -> route.userWalletId
            else -> null
        }

        uiMessageSender.send(
            DialogMessage(
                message = resourceReference(R.string.access_code_alert_skip_description),
                title = resourceReference(R.string.access_code_alert_skip_title),
                firstAction = EventMessageAction(
                    title = resourceReference(R.string.common_cancel),
                    onClick = {},
                ),
                secondAction = EventMessageAction(
                    title = resourceReference(R.string.access_code_alert_skip_ok),
                    onClick = {
                        if (userWalletId != null) {
                            modelScope.launch(NonCancellable) {
                                setAccessCodeSkippedUseCase(userWalletId, true)
                            }
                            hotWalletRestoreSyncer.onAuthSettled(userWalletId, accessCode = null)
                        }
                        navigateToPushNotificationsOrNext()
                    },
                ),
                shouldDismissOnFirstAction = true,
            ),
        )
    }

    inner class HotWalletStepperComponentModelCallback : HotWalletStepperComponent.ModelCallback {
        var canSkip = true

        override fun onBackClick() {
            onChildBack()
        }

        override fun onSkipClick() {
            if (canSkip) {
                showSkipAccessCodeWarningDialog()
            }
        }
    }

    inner class AddExistingWalletImportModelCallbacks : AddExistingWalletImportComponent.ModelCallbacks {
        override fun onWalletImported(userWalletId: UserWalletId) {
            sendImportCompletedEvent(AnalyticsParam.BackupType.Manual)
            stackNavigation.replaceAll(AddExistingWalletRoute.BackupCompleted(userWalletId))
        }
    }

    inner class RestoreCloudBackupModelCallbacks : RestoreCloudBackupComponent.ModelCallbacks {
        override fun onWalletImported(userWalletId: UserWalletId) {
            sendImportCompletedEvent(AnalyticsParam.BackupType.Cloud)
            stackNavigation.replaceAll(AddExistingWalletRoute.BackupCompleted(userWalletId))
        }

        override fun onBack() {
            router.pop()
        }
    }

    private fun sendImportCompletedEvent(backupType: AnalyticsParam.BackupType) {
        analyticsEventHandler.send(
            event = onboardingAnalyticsEvents.importCompletedScreenOpened(backupType = backupType),
        )
    }

    inner class ManualBackupCompletedModelCallbacks : ManualBackupCompletedComponent.ModelCallbacks {
        override fun onContinueClick(userWalletId: UserWalletId) {
            analyticsEventHandler.send(
                event = WalletSettingsAnalyticEvents.AccessCodeScreenOpened(source = analyticsSource.value),
            )
            stackNavigation.replaceAll(AddExistingWalletRoute.SetAccessCode(userWalletId))
        }

        override fun onUpgradeClick(userWalletId: UserWalletId) = Unit
    }

    inner class AccessCodeModelCallbacks : AccessCodeComponent.ModelCallbacks {
        override fun onNewAccessCodeInput(userWalletId: UserWalletId, accessCode: String) {
            analyticsEventHandler.send(
                event = WalletSettingsAnalyticEvents.ReEnterAccessCodeScreen(source = analyticsSource.value),
            )
            stackNavigation.push(AddExistingWalletRoute.ConfirmAccessCode(userWalletId, accessCode))
        }

        override fun onAccessCodeUpdateStarted(userWalletId: UserWalletId) {
            hotWalletStepperComponentModelCallback.canSkip = false
        }

        override fun onAccessCodeUpdated(userWalletId: UserWalletId, accessCode: String) {
            hotWalletStepperComponentModelCallback.canSkip = true
            hotWalletRestoreSyncer.onAuthSettled(userWalletId, accessCode.toCharArray())
            navigateToPushNotificationsOrNext()
        }
    }

    inner class PushNotificationsCallbacks : PushNotificationsModelCallbacks {
        override fun onAllowSystemPermission() {
            navigateToSetupFinished()
        }

        override fun onDenySystemPermission() {
            navigateToSetupFinished()
        }

        override fun onDismiss() {
            navigateToSetupFinished()
        }
    }

    inner class MobileWalletSetupFinishedModelCallbacks :
        MobileWalletSetupFinishedComponent.ModelCallbacks {
        override fun onFinishClick() {
            router.replaceAll(WalletFeatureEntry)
        }
    }
}