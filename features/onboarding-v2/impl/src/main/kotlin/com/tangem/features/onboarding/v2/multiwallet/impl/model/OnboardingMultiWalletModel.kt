package com.tangem.features.onboarding.v2.multiwallet.impl.model

import com.tangem.common.ui.userwallet.converter.ArtworkUMConverter
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.cloudbackup.usecase.DeleteWalletCloudBackupUseCase
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ProductType
import com.tangem.domain.onboarding.repository.OnboardingRepository
import com.tangem.domain.wallets.usecase.GetCardImageUseCase
import com.tangem.features.hotwallet.HotWalletFeatureToggles
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent
import com.tangem.features.onboarding.v2.common.ui.interruptBackupDialog
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.multiwallet.impl.model.OnboardingMultiWalletState.FinalizeStage
import com.tangem.features.onboarding.v2.multiwallet.impl.ui.state.OnboardingMultiWalletUM
import com.tangem.features.onboarding.v2.title.OnboardingTitle
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.operations.attestation.ArtworkSize
import com.tangem.operations.backup.BackupService
import com.tangem.sdk.api.BackupServiceProvider
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class OnboardingMultiWalletModel @Inject constructor(
    paramsContainer: ParamsContainer,
    analyticsHandler: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val backupServiceProvider: BackupServiceProvider,
    private val onboardingRepository: OnboardingRepository,
    private val getCardImageUseCase: GetCardImageUseCase,
    private val uiMessageSender: UiMessageSender,
    private val artworkUMConverter: ArtworkUMConverter,
    private val appScope: AppCoroutineScope,
    private val deleteWalletCloudBackupUseCase: DeleteWalletCloudBackupUseCase,
    private val hotWalletFeatureToggles: HotWalletFeatureToggles,
) : Model() {
    private val params = paramsContainer.require<OnboardingMultiWalletComponent.Params>()
    private val _uiState = MutableStateFlow(OnboardingMultiWalletUM())

    val state = MutableStateFlow(
        OnboardingMultiWalletState(
            currentStep = getInitialStep(),
            currentScanResponse = params.scanResponse,
            accessCode = null,
            isThreeCards = isThreeCardsInit(),
            resultUserWallet = null,
            startFromFinalize = getInitialStartFromFinalize(),
        ),
    )
    val backups = MutableStateFlow(MultiWalletChildParams.Backup())
    val uiState = _uiState.asStateFlow()

    init {
        if (params.mode.isOnboardingStart()) analyticsHandler.send(OnboardingAnalyticsEvent.Onboarding.Started())
        initScreenTitle()
        loadCardArtwork()
        subscribeToBackups()
    }

    fun onBack() {
        uiMessageSender.send(
            interruptBackupDialog(
                onConfirm = {
                    modelScope.launch {
                        onboardingRepository.clearUnfinishedFinalizeOnboarding()
                        if (params.mode is OnboardingMultiWalletComponent.Mode.AddressSync) {
                            if (params.mode.isWalletStarted) {
                                router.popTo(WalletFeatureEntry)
                            } else {
                                router.replaceAll(WalletFeatureEntry)
                            }
                        } else {
                            router.pop()
                        }
                    }
                },
            ),
        )
    }

    fun onOnboardingFinished() {
        val mode = params.mode as? OnboardingMultiWalletComponent.Mode.UpgradeHotWallet ?: return
        if (!hotWalletFeatureToggles.isGoogleDriveBackupEnabled) return

        appScope.launch {
            deleteWalletCloudBackupUseCase(mode.userWalletId.stringValue)
                .onLeft { TangemLogger.e("Unable to delete the cloud backup after upgrade: $it") }
        }
    }

    private fun subscribeToBackups() {
        modelScope.launch {
            backups.collectLatest { backup ->
                when {
                    _uiState.value.artwork2 == null && backup.card2 != null -> {
                        val artwork =
                            getCardImageUseCase.invoke(
                                cardId = backup.card2.cardId,
                                cardPublicKey = backup.card2.cardPublicKey,
                                size = ArtworkSize.LARGE,
                                manufacturerName = backup.card2.manufacturer.name,
                                firmwareVersion = backup.card2.firmwareVersion,
                            )
                        _uiState.update {
                            it.copy(artwork2 = artworkUMConverter.convert(artwork))
                        }
                    }
                    _uiState.value.artwork3 == null && backup.card3 != null -> {
                        val artwork =
                            getCardImageUseCase.invoke(
                                cardId = backup.card3.cardId,
                                cardPublicKey = backup.card3.cardPublicKey,
                                size = ArtworkSize.LARGE,
                                manufacturerName = backup.card3.manufacturer.name,
                                firmwareVersion = backup.card3.firmwareVersion,
                            )
                        _uiState.update {
                            it.copy(artwork3 = artworkUMConverter.convert(artwork))
                        }
                    }
                }
            }
        }
    }

    private fun getInitialStep(): OnboardingMultiWalletState.Step {
        val scanResponse = params.scanResponse
        val card = scanResponse.card

        return when {
            params.mode is OnboardingMultiWalletComponent.Mode.UpgradeHotWallet -> {
                OnboardingMultiWalletState.Step.UpgradeWallet
            }
            params.mode == OnboardingMultiWalletComponent.Mode.ContinueFinalize -> {
                OnboardingMultiWalletState.Step.Finalize
            }
            params.mode is OnboardingMultiWalletComponent.Mode.AddressSync -> {
                OnboardingMultiWalletState.Step.AddressSync
            }
            // Add backup button
            // Wallet1 without backup and userwallet's scanResponse doesn't contain primary card.
            card.wallets.isNotEmpty() && card.backupStatus == CardDTO.BackupStatus.NoBackup &&
                scanResponse.primaryCard == null -> OnboardingMultiWalletState.Step.ScanPrimary

            card.wallets.isNotEmpty() && card.backupStatus == CardDTO.BackupStatus.NoBackup -> {
                if (scanResponse.productType == ProductType.Wallet) {
                    OnboardingMultiWalletState.Step.ChooseBackupOption
                } else {
                    OnboardingMultiWalletState.Step.AddBackupDevice
                }
            }
            card.wallets.isNotEmpty() && card.backupStatus?.isActive == true ->
                OnboardingMultiWalletState.Step.Finalize
            else ->
                OnboardingMultiWalletState.Step.CreateWallet
        }
    }

    private fun getInitialStartFromFinalize(): FinalizeStage? {
        val backupService = backupServiceProvider.backupService
        return when (val state = backupService.currentState) {
            BackupService.State.FinalizingPrimaryCard -> FinalizeStage.ScanPrimaryCard
            is BackupService.State.FinalizingBackupCard -> if (state.index == 1) {
                FinalizeStage.ScanBackupFirstCard
            } else {
                FinalizeStage.ScanBackupSecondCard
            }
            else -> null
        }
    }

    private fun isThreeCardsInit(): Boolean {
        val backupService = backupServiceProvider.backupService
        return when (backupService.currentState) {
            BackupService.State.FinalizingPrimaryCard,
            is BackupService.State.FinalizingBackupCard,
            -> {
                backupService.addedBackupCardsCount > 1
            }
            else -> true
        }
    }

    private fun initScreenTitle() {
        val title = screenTitleByStep(getInitialStep())
        params.titleProvider.changeTitle(
            title = OnboardingTitle(text = title),
        )
    }

    private fun loadCardArtwork() {
        modelScope.launch {
            val artwork =
                getCardImageUseCase.invoke(
                    cardId = params.scanResponse.card.cardId,
                    cardPublicKey = params.scanResponse.card.cardPublicKey,
                    size = ArtworkSize.LARGE,
                    manufacturerName = params.scanResponse.card.manufacturer.name,
                    firmwareVersion = params.scanResponse.card.firmwareVersion.toSdkFirmwareVersion(),
                )

            _uiState.update {
                it.copy(artwork1 = artworkUMConverter.convert(artwork))
            }
        }
    }
}

private fun OnboardingMultiWalletComponent.Mode.isOnboardingStart(): Boolean = when (this) {
    OnboardingMultiWalletComponent.Mode.Onboarding,
    OnboardingMultiWalletComponent.Mode.AddBackup,
    OnboardingMultiWalletComponent.Mode.ContinueFinalize,
    is OnboardingMultiWalletComponent.Mode.UpgradeHotWallet,
    -> true
    is OnboardingMultiWalletComponent.Mode.AddressSync -> false
}