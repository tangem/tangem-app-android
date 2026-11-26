package com.tangem.features.hotwallet.wallethardwarebackup.model

import arrow.core.getOrElse
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.components.bottomsheets.message.icon
import com.tangem.core.ui.components.bottomsheets.message.infoBlock
import com.tangem.core.ui.components.bottomsheets.message.onClick
import com.tangem.core.ui.components.bottomsheets.message.primaryButton
import com.tangem.core.ui.components.label.entity.LabelStyle
import com.tangem.core.ui.components.label.entity.LabelUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.bottomSheetMessage
import com.tangem.domain.cloudbackup.usecase.GetCloudBackupStatusUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.sociallogin.SocialLoginFeatureToggles
import com.tangem.domain.sociallogin.models.SocialLoginProvider
import com.tangem.domain.sociallogin.usecase.IsSocialBackupCompletedUseCase
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.domain.wallets.analytics.toAnalyticsState
import com.tangem.domain.wallets.usecase.GenerateBuyTangemCardLinkUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.domain.wallets.usecase.UnlockHotWalletContextualUseCase
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.hotwallet.HotWalletFeatureEntry.WalletHardwareBackup
import com.tangem.features.hotwallet.HotWalletFeatureToggles
import com.tangem.features.hotwallet.WalletHardwareBackupComponent
import com.tangem.features.hotwallet.entry.HotWalletInnerRoute
import com.tangem.features.hotwallet.impl.R
import com.tangem.features.hotwallet.wallethardwarebackup.entity.WalletHardwareBackupUM
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class WalletHardwareBackupModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val generateBuyTangemCardLinkUseCase: GenerateBuyTangemCardLinkUseCase,
    private val unlockHotWalletContextualUseCase: UnlockHotWalletContextualUseCase,
    private val urlOpener: UrlOpener,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val messageSender: UiMessageSender,
    private val trackingContextProxy: TrackingContextProxy,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val hotWalletFeatureToggles: HotWalletFeatureToggles,
    private val getCloudBackupStatusUseCase: GetCloudBackupStatusUseCase,
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase,
    private val socialLoginFeatureToggles: SocialLoginFeatureToggles,
    private val isSocialBackupCompletedUseCase: IsSocialBackupCompletedUseCase,
) : Model() {

    private val params = paramsContainer.require<WalletHardwareBackupComponent.Params>()

    internal val uiState: StateFlow<WalletHardwareBackupUM>
        field = MutableStateFlow(
            WalletHardwareBackupUM(
                onBackClick = { router.pop() },
                blocks = persistentListOf(
                    WalletHardwareBackupUM.Block(
                        title = resourceReference(R.string.hw_backup_hardware_create_title),
                        titleLabel = LabelUM(
                            text = resourceReference(R.string.common_recommended),
                            style = LabelStyle.ACCENT,
                        ),
                        description = resourceReference(R.string.hw_backup_hardware_create_description),
                        onClick = ::onCreateNewWalletClick,
                    ),
                    WalletHardwareBackupUM.Block(
                        title = resourceReference(R.string.hw_backup_hardware_upgrade_title),
                        titleLabel = null,
                        description = resourceReference(R.string.hw_backup_hardware_upgrade_description),
                        onClick = ::onUpgradeCurrentWalletClick,
                    ),
                ),
                onBuyClick = ::onBuyClick,
            ),
        )

    init {
        trackingContextProxy.addHotWalletContext()
        analyticsEventHandler.send(
            WalletSettingsAnalyticEvents.HardwareBackupScreenOpened(source = params.source.toAnalyticsSource()),
        )
    }

    override fun onDestroy() {
        trackingContextProxy.removeContext()
        super.onDestroy()
    }

    private fun saveSeedPhraseBeforeUpgradeBS(
        cloudBackupState: AnalyticsParam.CloudBackupState?,
        isSocialBackedUp: Boolean,
    ) = run {
        analyticsEventHandler.send(
            WalletSettingsAnalyticEvents.NoticeBackupFirst(
                source = AnalyticsParam.ScreensSources.HardwareWallet.value,
                action = WalletSettingsAnalyticEvents.NoticeBackupFirst.Action.Upgrade,
                cloudBackupState = cloudBackupState,
                isBackedUp = false.takeIf { hotWalletFeatureToggles.isGoogleDriveBackupEnabled },
                isSocialBackedUp = isSocialBackedUp.takeIf { socialLoginFeatureToggles.isSocialLoginEnabled },
            ),
        )
        bottomSheetMessage {
            infoBlock {
                icon(R.drawable.ic_backup_repeat_24) {
                    type = MessageBottomSheetUM.Icon.Type.Accent
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                }
                title = resourceReference(R.string.hw_upgrade_save_seed_title)
                body = if (isSocialBackedUp) {
                    resourceReference(
                        R.string.hw_upgrade_save_seed_description_social,
                        wrappedList(SocialLoginProvider.Google.displayName),
                    )
                } else {
                    resourceReference(R.string.hw_upgrade_save_seed_description)
                }
            }
            primaryButton {
                text = resourceReference(R.string.hw_upgrade_save_seed_action)
                onClick {
                    router.push(
                        HotWalletInnerRoute.CreateWalletBackup(
                            userWalletId = params.userWalletId,
                            isUpgradeFlow = true,
                            analyticsSource = AnalyticsParam.ScreensSources.HardwareWallet.value,
                            analyticsAction = WalletSettingsAnalyticEvents.RecoveryPhraseScreenAction.Upgrade.value,
                        ),
                    )
                    closeBs()
                }
            }
        }
    }

    private fun onCreateNewWalletClick() {
        analyticsEventHandler.send(WalletSettingsAnalyticEvents.ButtonCreateNewWallet())
        router.push(HotWalletFeatureEntry.CreateHardwareWallet(source = AnalyticsParam.ScreensSources.CreateWallet))
    }

    private fun onUpgradeCurrentWalletClick() {
        val userWallet = getUserWalletUseCase.invoke(params.userWalletId)
            .getOrElse { error("Cannot find user wallet with id: ${params.userWalletId.stringValue}") }
        if (userWallet is UserWallet.Hot) {
            analyticsEventHandler.send(WalletSettingsAnalyticEvents.ButtonUpgradeCurrent())
            modelScope.launch {
                // Social recovery does not survive the upgrade: the account is released for a new wallet, and
                // signing in no longer restores this one. So for a social wallet only the seed phrase counts.
                val isSocialBackedUp = isSocialBackupCompletedUseCase(userWallet.walletId)
                val isNoticeNeeded = if (isSocialBackedUp) {
                    !userWallet.isBackedUp
                } else {
                    !isWalletBackedUpUseCase(userWallet)
                }
                if (isNoticeNeeded) {
                    messageSender.send(saveSeedPhraseBeforeUpgradeBS(resolveCloudBackupState(), isSocialBackedUp))
                } else {
                    val hotWalletId = userWallet.hotWalletId
                    when (hotWalletId.authType) {
                        HotWalletId.AuthType.NoPassword -> {
                            router.push(HotWalletInnerRoute.UpgradeWallet(userWalletId = params.userWalletId))
                        }
                        HotWalletId.AuthType.Password,
                        HotWalletId.AuthType.Biometry,
                        -> {
                            unlockHotWalletContextualUseCase.invoke(hotWalletId)
                                .onLeft {
                                    TangemLogger.e("Unable to unlock wallet with id ${params.userWalletId}", it)
                                }
                                .onRight {
                                    router.push(HotWalletInnerRoute.UpgradeWallet(userWalletId = params.userWalletId))
                                }
                        }
                    }
                }
            }
        }
    }

    private suspend fun resolveCloudBackupState(): AnalyticsParam.CloudBackupState? {
        if (!hotWalletFeatureToggles.isGoogleDriveBackupEnabled) return null

        return getCloudBackupStatusUseCase(params.userWalletId.stringValue).toAnalyticsState()
    }

    private fun onBuyClick() {
        analyticsEventHandler.send(Basic.ButtonBuy(source = AnalyticsParam.ScreensSources.HardwareWallet))
        modelScope.launch {
            generateBuyTangemCardLinkUseCase
                .invoke(GenerateBuyTangemCardLinkUseCase.Source.Backup).let { urlOpener.openUrl(it) }
        }
    }
}

private fun WalletHardwareBackup.Source.toAnalyticsSource(): AnalyticsParam.ScreensSources = when (this) {
    WalletHardwareBackup.Source.UPGRADE_BANNER -> AnalyticsParam.ScreensSources.UpgradeBanner
    WalletHardwareBackup.Source.PERMANENT_BANNER -> AnalyticsParam.ScreensSources.PermanentBanner
    WalletHardwareBackup.Source.WALLET_SETTINGS -> AnalyticsParam.ScreensSources.WalletSettings
    WalletHardwareBackup.Source.BACKUP -> AnalyticsParam.ScreensSources.Backup
}