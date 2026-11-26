package com.tangem.features.hotwallet.addexistingwallet.entry.routing

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.hotwallet.addexistingwallet.entry.AddExistingWalletModel
import com.tangem.features.hotwallet.addexistingwallet.im.port.AddExistingWalletImportComponent
import com.tangem.features.hotwallet.restorecloudbackup.RestoreCloudBackupComponent
import com.tangem.features.hotwallet.manualbackup.completed.ManualBackupCompletedComponent
import com.tangem.features.hotwallet.accesscode.AccessCodeComponent
import com.tangem.features.hotwallet.setupfinished.MobileWalletSetupFinishedComponent
import com.tangem.features.pushnotifications.api.PushNotificationsComponent
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsParams
import javax.inject.Inject

internal class AddExistingWalletChildFactory @Inject constructor(
    private val pushNotificationsComponent: PushNotificationsComponent.Factory,
    private val accessCodeComponentFactory: AccessCodeComponent.Factory,
) {

    fun createChild(
        route: AddExistingWalletRoute,
        childContext: AppComponentContext,
        model: AddExistingWalletModel,
    ): ComposableContentComponent {
        return when (route) {
            is AddExistingWalletRoute.Import -> AddExistingWalletImportComponent(
                context = childContext,
                params = AddExistingWalletImportComponent.Params(
                    callbacks = model.addExistingWalletImportModelCallbacks,
                    analyticsSource = model.importAnalyticsSource,
                ),
            )
            is AddExistingWalletRoute.RestoreCloudBackup -> RestoreCloudBackupComponent(
                context = childContext,
                params = RestoreCloudBackupComponent.Params(
                    callbacks = model.restoreCloudBackupModelCallbacks,
                    analyticsSource = model.importAnalyticsSource,
                ),
            )
            is AddExistingWalletRoute.BackupCompleted -> ManualBackupCompletedComponent(
                context = childContext,
                params = ManualBackupCompletedComponent.Params(
                    userWalletId = route.userWalletId,
                    callbacks = model.manualBackupCompletedModelCallbacks,
                    isImportFlow = true,
                ),
            )
            is AddExistingWalletRoute.SetAccessCode -> accessCodeComponentFactory.create(
                context = childContext,
                params = AccessCodeComponent.Params(
                    userWalletId = route.userWalletId,
                    callbacks = model.accessCodeModelCallbacks,
                ),
            )
            is AddExistingWalletRoute.ConfirmAccessCode -> accessCodeComponentFactory.create(
                context = childContext,
                params = AccessCodeComponent.Params(
                    accessCodeToConfirm = route.accessCode,
                    userWalletId = route.userWalletId,
                    callbacks = model.accessCodeModelCallbacks,
                ),
            )
            is AddExistingWalletRoute.PushNotifications -> pushNotificationsComponent.create(
                context = childContext,
                params = PushNotificationsParams(
                    modelCallbacks = model.pushNotificationsCallbacks,
                    source = PushNotificationsFeatureEntry.Source.FirstSignIn,
                    isBackHandledByHost = true,
                ),
            )
            is AddExistingWalletRoute.SetupFinished -> MobileWalletSetupFinishedComponent(
                context = childContext,
                params = MobileWalletSetupFinishedComponent.Params(
                    callbacks = model.mobileWalletSetupFinishedModelCallbacks,
                ),
            )
        }
    }
}