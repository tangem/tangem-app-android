package com.tangem.features.hotwallet.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.hotwallet.AddExistingWalletComponent
import com.tangem.features.hotwallet.CreateHardwareWalletComponent
import com.tangem.features.hotwallet.CreateMobileWalletComponent
import com.tangem.features.hotwallet.ForgetWalletComponent
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.hotwallet.UpdateAccessCodeComponent
import com.tangem.features.hotwallet.ViewPhraseComponent
import com.tangem.features.hotwallet.WalletActivationComponent
import com.tangem.features.hotwallet.WalletBackupComponent
import com.tangem.features.hotwallet.WalletHardwareBackupComponent
import javax.inject.Inject

@Suppress("LongParameterList")
internal class DefaultHotWalletComponentFactory @Inject constructor(
    private val addExistingWalletComponentFactory: AddExistingWalletComponent.Factory,
    private val createHardwareWalletComponentFactory: CreateHardwareWalletComponent.Factory,
    private val createMobileWalletComponentFactory: CreateMobileWalletComponent.Factory,
    private val forgetWalletComponentFactory: ForgetWalletComponent.Factory,
    private val updateAccessCodeComponentFactory: UpdateAccessCodeComponent.Factory,
    private val viewPhraseComponentFactory: ViewPhraseComponent.Factory,
    private val walletBackupComponentFactory: WalletBackupComponent.Factory,
    private val walletActivationComponentFactory: WalletActivationComponent.Factory,
    private val walletHardwareBackupComponentFactory: WalletHardwareBackupComponent.Factory,
) : FeatureComponentFactory<HotWalletFeatureEntry> {

    override fun create(context: AppComponentContext, entry: HotWalletFeatureEntry): ComposableContentComponent =
        when (entry) {
            is HotWalletFeatureEntry.WalletBackup -> walletBackupComponentFactory.create(
                context = context,
                params = WalletBackupComponent.Params(
                    userWalletId = entry.userWalletId,
                    isColdWalletOptionShown = entry.isColdWalletOptionShown,
                ),
            )
            is HotWalletFeatureEntry.WalletHardwareBackup -> walletHardwareBackupComponentFactory.create(
                context = context,
                params = WalletHardwareBackupComponent.Params(
                    userWalletId = entry.userWalletId,
                    source = entry.source,
                ),
            )
            is HotWalletFeatureEntry.CreateHardwareWallet -> createHardwareWalletComponentFactory.create(
                context = context,
                params = CreateHardwareWalletComponent.Params(source = entry.source),
            )
            is HotWalletFeatureEntry.CreateMobileWallet -> createMobileWalletComponentFactory.create(
                context = context,
                params = CreateMobileWalletComponent.Params(
                    source = entry.source,
                ),
            )
            is HotWalletFeatureEntry.AddExistingWallet -> addExistingWalletComponentFactory.create(
                context = context,
                params = AddExistingWalletComponent.Params(
                    mode = entry.mode,
                    shouldSendOnboardingStarted = entry.shouldSendOnboardingStarted,
                    analyticsSource = entry.analyticsSource,
                ),
            )
            is HotWalletFeatureEntry.UpdateAccessCode -> updateAccessCodeComponentFactory.create(
                context = context,
                params = UpdateAccessCodeComponent.Params(
                    userWalletId = entry.userWalletId,
                    source = entry.source,
                    nextScreen = entry.nextScreen,
                    shouldShowBackButton = entry.shouldShowBackButton,
                    canSkip = entry.canSkip,
                ),
            )
            is HotWalletFeatureEntry.ViewPhrase -> viewPhraseComponentFactory.create(
                context = context,
                params = ViewPhraseComponent.Params(
                    userWalletId = entry.userWalletId,
                ),
            )
            is HotWalletFeatureEntry.ForgetWallet -> forgetWalletComponentFactory.create(
                context = context,
                params = ForgetWalletComponent.Params(
                    userWalletId = entry.userWalletId,
                    shouldDeleteCloudBackup = entry.shouldDeleteCloudBackup,
                    shouldDeleteSocialRecovery = entry.shouldDeleteSocialRecovery,
                ),
            )
            is HotWalletFeatureEntry.WalletActivation -> walletActivationComponentFactory.create(
                context = context,
                params = WalletActivationComponent.Params(
                    userWalletId = entry.userWalletId,
                    isBackupExists = entry.isBackupExists,
                ),
            )
        }
}