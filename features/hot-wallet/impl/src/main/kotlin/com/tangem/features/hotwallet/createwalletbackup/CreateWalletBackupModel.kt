package com.tangem.features.hotwallet.createwalletbackup

import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.push
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.popTo
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.domain.wallets.usecase.ClearHotWalletContextualUnlockUseCase
import com.tangem.features.hotwallet.CreateWalletBackupComponent
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.hotwallet.createwalletbackup.routing.CreateWalletBackupRoute
import com.tangem.features.hotwallet.entry.HotWalletInnerRoute
import com.tangem.features.hotwallet.manualbackup.check.ManualBackupCheckComponent
import com.tangem.features.hotwallet.manualbackup.completed.ManualBackupCompletedComponent
import com.tangem.features.hotwallet.manualbackup.phrase.ManualBackupPhraseComponent
import com.tangem.features.hotwallet.manualbackup.start.ManualBackupStartComponent
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class CreateWalletBackupModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val trackingContextProxy: TrackingContextProxy,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents,
    private val clearHotWalletContextualUnlockUseCase: ClearHotWalletContextualUnlockUseCase,
) : Model() {

    val params = paramsContainer.require<CreateWalletBackupComponent.Params>()

    val manualBackupStartModelCallbacks = ManualBackupStartModelCallbacks()
    val manualBackupPhraseModelCallbacks = ManualBackupPhraseModelCallbacks()
    val manualBackupCheckModelCallbacks = ManualBackupCheckModelCallbacks()
    val manualBackupCompletedModelCallbacks = ManualBackupCompletedModelCallbacks()

    val stackNavigation = StackNavigation<CreateWalletBackupRoute>()
    val startRoute = CreateWalletBackupRoute.RecoveryPhraseStart
    val currentRoute: MutableStateFlow<CreateWalletBackupRoute> = MutableStateFlow(startRoute)

    init {
        trackingContextProxy.addHotWalletContext()
        analyticsEventHandler.send(
            event = WalletSettingsAnalyticEvents.RecoveryPhraseScreenInfo(
                source = params.analyticsSource,
                action = params.analyticsAction,
            ),
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        trackingContextProxy.removeContext()
        clearHotWalletContextualUnlockUseCase.invoke(params.userWalletId)
            .onLeft { TangemLogger.e("Failed to clear the contextual unlock for ${params.userWalletId}", it) }
    }

    fun onBack() {
        when (currentRoute.value) {
            is CreateWalletBackupRoute.RecoveryPhraseStart -> router.pop()
            is CreateWalletBackupRoute.RecoveryPhrase -> stackNavigation.pop()
            is CreateWalletBackupRoute.ConfirmBackup -> stackNavigation.pop()
            is CreateWalletBackupRoute.BackupCompleted -> router.pop()
        }
    }

    fun isBackButtonVisible(route: CreateWalletBackupRoute): Boolean = when (route) {
        is CreateWalletBackupRoute.RecoveryPhraseStart -> params.shouldShowBackButton
        else -> true
    }

    fun onManualBackupStarted() {
        analyticsEventHandler.send(
            event = WalletSettingsAnalyticEvents.RecoveryPhraseScreen(
                source = params.analyticsSource,
                action = params.analyticsAction,
            ),
        )
        stackNavigation.push(CreateWalletBackupRoute.RecoveryPhrase)
    }

    fun onManualBackupPhraseShown() {
        analyticsEventHandler.send(
            event = WalletSettingsAnalyticEvents.RecoveryPhraseCheck(
                source = params.analyticsSource,
                action = params.analyticsAction,
            ),
        )
        stackNavigation.push(CreateWalletBackupRoute.ConfirmBackup)
    }

    fun onManualBackupChecked() {
        analyticsEventHandler.send(
            event = WalletSettingsAnalyticEvents.BackupCompleteScreen(
                source = params.analyticsSource,
                action = params.analyticsAction,
                backupType = AnalyticsParam.BackupType.Manual,
            ),
        )
        analyticsEventHandler.send(
            event = onboardingAnalyticsEvents.backupFinished(backupType = AnalyticsParam.BackupType.Manual),
        )
        stackNavigation.push(
            configuration = CreateWalletBackupRoute.BackupCompleted(
                isUpgradeFlow = params.isUpgradeFlow,
                isLastScreen = params.nextScreen == null,
            ),
        )
    }

    fun onManualBackupCompleted() {
        val nextScreen = params.nextScreen
        if (nextScreen != null) {
            router.replaceCurrent(nextScreen)
        } else {
            router.pop()
        }
    }

    inner class ManualBackupStartModelCallbacks : ManualBackupStartComponent.ModelCallbacks {
        override fun onContinueClick() {
            onManualBackupStarted()
        }
    }

    inner class ManualBackupPhraseModelCallbacks : ManualBackupPhraseComponent.ModelCallbacks {
        override fun onContinueClick() {
            onManualBackupPhraseShown()
        }
    }

    inner class ManualBackupCheckModelCallbacks : ManualBackupCheckComponent.ModelCallbacks {
        override fun onCompleteClick() {
            onManualBackupChecked()
        }
    }

    inner class ManualBackupCompletedModelCallbacks : ManualBackupCompletedComponent.ModelCallbacks {
        override fun onContinueClick(userWalletId: UserWalletId) {
            onManualBackupCompleted()
        }

        override fun onUpgradeClick(userWalletId: UserWalletId) {
            // Back to the Hardware wallet screen that started the backup, as when no backup was needed
            router.popTo<HotWalletFeatureEntry.WalletHardwareBackup>()
            router.push(
                HotWalletInnerRoute.UpgradeWallet(
                    userWalletId = userWalletId,
                ),
            )
        }
    }
}