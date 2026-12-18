package com.tangem.features.onboarding.v2.multiwallet.impl.child.finalize.model

import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import com.tangem.common.CompletionResult
import com.tangem.common.card.Card
import com.tangem.common.card.FirmwareVersion
import com.tangem.common.core.TangemError
import com.tangem.common.core.TangemSdkError
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.card.BackupValidator
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.card.repository.CardRepository
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.scan.isRing
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.requireColdWallet
import com.tangem.domain.models.wallet.requireHotWallet
import com.tangem.domain.onboarding.repository.OnboardingRepository
import com.tangem.domain.wallets.backup.CardBackupConverter
import com.tangem.domain.wallets.builder.ColdUserWalletBuilder
import com.tangem.domain.wallets.derivations.DerivationsHelper
import com.tangem.domain.wallets.derivations.derivationStyleProvider
import com.tangem.domain.wallets.models.backup.CardBackupError
import com.tangem.domain.wallets.models.backup.CardBackupStatus
import com.tangem.domain.wallets.models.backup.WalletCardBackup
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.domain.wallets.usecase.SyncWalletWithRemoteUseCase
import com.tangem.domain.wallets.usecase.UpdateWalletUseCase
import com.tangem.features.onboarding.v2.common.analytics.OnboardingEvent
import com.tangem.features.onboarding.v2.common.ui.CantLeaveBackupDialog
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.multiwallet.impl.child.accessCodeSource
import com.tangem.features.onboarding.v2.multiwallet.impl.child.finalize.MultiWalletFinalizeComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.child.finalize.ui.state.MultiWalletFinalizeUM
import com.tangem.features.onboarding.v2.multiwallet.impl.common.WalletCardsBackupReporter
import com.tangem.features.onboarding.v2.multiwallet.impl.common.usedSeedPhrase
import com.tangem.features.onboarding.v2.multiwallet.impl.common.ui.resetCardDialog
import com.tangem.features.onboarding.v2.multiwallet.impl.model.OnboardingMultiWalletState.FinalizeStage.*
import com.tangem.features.onboarding.v2.util.ResetCardsComponent
import com.tangem.operations.backup.BackupService
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import com.tangem.sdk.R
import com.tangem.sdk.api.AccessCodePasswordSaver
import com.tangem.sdk.api.AccessCodeSaveResult
import com.tangem.sdk.api.BackupServiceProvider
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested
import com.tangem.sdk.api.experiments.SimpleRestoreExperiments
import com.tangem.utils.StringsSigns
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.tangem.domain.sociallogin.usecase.DeleteSocialBackupAfterUpgradeUseCase
import com.tangem.domain.sociallogin.usecase.IsSocialBackupCompletedUseCase
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@Suppress("LongParameterList", "LargeClass")
@Stable
@ModelScoped
internal class MultiWalletFinalizeModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val backupServiceProvider: BackupServiceProvider,
    private val tangemSdkManager: TangemSdkManager,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val coldUserWalletBuilderFactory: ColdUserWalletBuilder.Factory,
    private val saveWalletUseCase: SaveWalletUseCase,
    private val getUserWalletsUseCase: GetWalletsUseCase,
    private val updateWalletUseCase: UpdateWalletUseCase,
    private val syncWalletWithRemoteUseCase: SyncWalletWithRemoteUseCase,
    private val cardRepository: CardRepository,
    private val onboardingRepository: OnboardingRepository,
    private val walletsRepository: WalletsRepository,
    private val uiMessageSender: UiMessageSender,
    private val backupValidator: BackupValidator,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val derivationsHelper: DerivationsHelper,
    private val walletCardsBackupReporter: WalletCardsBackupReporter,
    private val deleteSocialBackupAfterUpgradeUseCase: DeleteSocialBackupAfterUpgradeUseCase,
    private val isSocialBackupCompletedUseCase: IsSocialBackupCompletedUseCase,
    private val accessCodePasswordSaver: AccessCodePasswordSaver,
    private val simpleRestoreExperiments: SimpleRestoreExperiments,
) : Model() {

    private val params = paramsContainer.require<MultiWalletChildParams>()
    private val multiWalletState get() = params.multiWalletState
    private val _uiState = MutableStateFlow(getInitialState())

    private val backupCardIds = backupServiceProvider.backupService.backupCardIds

    /** Cards finalized in this session, the only place their curves and backup status are available */
    private val finalizedCards = mutableMapOf<WalletCardBackup.Role, CardDTO>()

    private var hasWalletBackupError = false
    private var hasRing = false

    val uiState = _uiState.asStateFlow()
    val onBackFlow = MutableSharedFlow<Unit>()
    val onEvent = MutableSharedFlow<MultiWalletFinalizeComponent.Event>()
    val resetCardsModelCallbacks = ResetCardsModelCallbacks()
    val startFullResetFlow = MutableSharedFlow<UserWallet.Cold>()

    init {
        modelScope.launch {
            // sets proper artwork state for initial step
            // (if we start from backup cards, we need to show proper artwork) ([REDACTED_TASK_KEY])
            when (getInitialStep()) {
                MultiWalletFinalizeUM.Step.Primary -> { /* state is already set */
                }
                MultiWalletFinalizeUM.Step.BackupDevice1 -> {
                    onEvent.emit(MultiWalletFinalizeComponent.Event.OneBackupCardAdded)
                }
                MultiWalletFinalizeUM.Step.BackupDevice2 -> {
                    onEvent.emit(MultiWalletFinalizeComponent.Event.OneBackupCardAdded)
                    onEvent.emit(MultiWalletFinalizeComponent.Event.TwoBackupCardsAdded)
                }
            }
        }
    }

    fun onBack() {
        if (uiState.value.shouldScanPrimary) {
            modelScope.launch { onBackFlow.emit(Unit) }
        } else {
            uiMessageSender.send(CantLeaveBackupDialog)
        }
    }

    private fun getInitialState(): MultiWalletFinalizeUM {
        val backupService = backupServiceProvider.backupService
        val initialStep = getInitialStep()

        val batchId = when (initialStep) {
            MultiWalletFinalizeUM.Step.Primary -> backupService.primaryCardBatchId
            MultiWalletFinalizeUM.Step.BackupDevice1 -> backupService.backupCardsBatchIds.getOrNull(0)
            MultiWalletFinalizeUM.Step.BackupDevice2 -> backupService.backupCardsBatchIds.getOrNull(1)
        }

        val cardId = when (initialStep) {
            MultiWalletFinalizeUM.Step.Primary -> backupService.primaryCardId
            MultiWalletFinalizeUM.Step.BackupDevice1 -> backupService.backupCardIds.getOrNull(0)
            MultiWalletFinalizeUM.Step.BackupDevice2 -> backupService.backupCardIds.getOrNull(1)
        }

        return MultiWalletFinalizeUM(
            isRing = batchId?.let { isRing(it) } == true,
            onScanClick = ::onLinkClick,
            shouldScanPrimary = initialStep == MultiWalletFinalizeUM.Step.Primary,
            cardNumber = cardId?.lastMasked().orEmpty(),
            step = initialStep,
        )
    }

    private fun getInitialStep(): MultiWalletFinalizeUM.Step {
        val startFromFinalize =
            params.multiWalletState.value.startFromFinalize ?: return MultiWalletFinalizeUM.Step.Primary

        return when (startFromFinalize) {
            ScanPrimaryCard -> MultiWalletFinalizeUM.Step.Primary
            ScanBackupFirstCard -> MultiWalletFinalizeUM.Step.BackupDevice1
            ScanBackupSecondCard -> MultiWalletFinalizeUM.Step.BackupDevice2
        }
    }

    private fun onLinkClick() {
        when (_uiState.value.step) {
            MultiWalletFinalizeUM.Step.Primary -> {
                writePrimaryCard()
            }
            MultiWalletFinalizeUM.Step.BackupDevice1 -> {
                writeBackupCard(cardIndex = 0)
            }
            MultiWalletFinalizeUM.Step.BackupDevice2 -> {
                writeBackupCard(cardIndex = 1)
            }
        }
    }

    private fun writePrimaryCard() {
        val backupService = backupServiceProvider.backupService
        val primaryCardBatchId = backupService.primaryCardBatchId ?: return
        val isRing = isRing(primaryCardBatchId)
        val iconScanRes = if (isRing) R.drawable.img_hand_scan_ring else null
        if (isRing) hasRing = true

        tangemSdkManager.changeProductType(isRing)
        backupService.proceedBackup(iconScanRes = iconScanRes) { result ->
            when (result) {
                is CompletionResult.Success -> {
                    analyticsEventHandler.send(OnboardingEvent.Backup.AccessCodeSet(params.accessCodeSource))
                    reportFinalizedCard(role = WalletCardBackup.Role.PRIMARY, card = CardDTO(result.data))

                    modelScope.launch {
                        onEvent.emit(MultiWalletFinalizeComponent.Event.OneBackupCardAdded)
                        // save scan response to preferences to be able
                        // to continue finalize process after app restart
                        onboardingRepository.saveUnfinishedFinalizeOnboarding(
                            scanResponse = multiWalletState.value.currentScanResponse,
                        )
                    }
                    _uiState.update { st ->
                        st.copy(
                            step = MultiWalletFinalizeUM.Step.BackupDevice1,
                            isRing = backupService.backupCardsBatchIds.getOrNull(0)?.let(::isRing) == true,
                            shouldScanPrimary = false,
                            cardNumber = backupService.backupCardIds.firstOrNull()?.lastMasked().orEmpty(),
                        )
                    }
                }
                is CompletionResult.Failure -> reportFailedCard(
                    role = WalletCardBackup.Role.PRIMARY,
                    error = result.error,
                )
            }
            tangemSdkManager.clearProductType()
        }
    }

    private fun writeBackupCard(cardIndex: Int) {
        val backupService = backupServiceProvider.backupService
        val backupCardBatchId = backupService.backupCardsBatchIds.getOrNull(cardIndex) ?: return
        val isRing = isRing(backupCardBatchId)
        val iconScanRes = if (isRing) R.drawable.img_hand_scan_ring else null
        if (isRing) hasRing = true

        val primaryScanResponse = multiWalletState.value.currentScanResponse
        val primaryCard = primaryScanResponse.card
        // Derivation via defaultDerivations is needed only for V8+ cards (publicKey is null before
        // backup, so keys can't be derived at wallet creation); for older firmware the default keys
        // are already derived in CreateProductWalletTask
        val shouldDeriveKeys = primaryCard.firmwareVersion >= FirmwareVersion.v8 &&
            cardIndex == backupService.addedBackupCardsCount - 1
        val defaultDerivations = if (shouldDeriveKeys) {
            derivationsHelper.getDefaultDerivationsWithCurves(
                derivationStyleProvider = primaryCard.derivationStyleProvider,
                cardId = primaryCard.cardId,
                isTestCard = primaryScanResponse.cardTypesResolver.isTestCard(),
                curves = backupService.primaryCreatedCurves,
            )
        } else {
            emptyMap()
        }
        backupService.proceedBackup(
            iconScanRes = iconScanRes,
            defaultDerivations = defaultDerivations,
        ) { result ->
            when (result) {
                is CompletionResult.Success -> {
                    if (backupValidator.isValidBackupStatus(CardDTO(result.data)).not()) {
                        hasWalletBackupError = true
                    }

                    WalletCardsBackupReporter.BACKUP_ROLES.getOrNull(cardIndex)?.let { role ->
                        reportFinalizedCard(role = role, card = CardDTO(result.data))
                    }
                    if (backupService.currentState == BackupService.State.Finished) {
                        result.data.updateScanResponseForV8()
                        finishBackup()
                    } else {
                        modelScope.launch { onEvent.emit(MultiWalletFinalizeComponent.Event.TwoBackupCardsAdded) }
                        _uiState.update { st ->
                            st.copy(
                                step = MultiWalletFinalizeUM.Step.BackupDevice2,
                                isRing = backupService.backupCardsBatchIds
                                    .getOrNull(cardIndex + 1)?.let { isRing(it) } == true,
                                cardNumber = backupService.backupCardIds.getOrNull(cardIndex + 1)
                                    ?.lastMasked().orEmpty(),
                            )
                        }
                    }
                }
                is CompletionResult.Failure -> {
                    WalletCardsBackupReporter.BACKUP_ROLES.getOrNull(cardIndex)?.let { role ->
                        reportFailedCard(role = role, error = result.error)
                    }

                    if (result.error is TangemSdkError.WalletAlreadyCreated) {
                        // show should reset dialog
                        handleActivationError()
                    }
                }
            }

            tangemSdkManager.clearProductType()
        }
    }

    private fun Card.updateScanResponseForV8() {
        // derivation for V8+ cards only on final backup step so we need to update scan response with derived keys here
        if (this.firmwareVersion >= FirmwareVersion.v8) {
            val currentScanResponse = params.multiWalletState.value.currentScanResponse
            val updatedDerivedKeys = currentScanResponse.derivedKeys.toMutableMap()
            this.wallets.forEach { wallet ->
                val publicKey = wallet.publicKey ?: return@forEach
                val derivedKeysMap = ExtendedPublicKeysMap(wallet.derivedKeys)
                updatedDerivedKeys[ByteArrayKey(publicKey)] = derivedKeysMap
            }
            // update scan response with derived keys and wallets because V8+ cards only after backup have publicKey
            params.multiWalletState.update { state ->
                state.copy(
                    currentScanResponse = currentScanResponse.copy(
                        derivedKeys = updatedDerivedKeys,
                        card = currentScanResponse.card.copy(
                            wallets = this.wallets.map { cardWallet -> CardDTO.Wallet(cardWallet) },
                        ),
                    ),
                )
            }
        }
    }

    @Suppress("LongMethod")
    private fun finishBackup() {
        modelScope.launch {
            setLoading(true)
            val scanResponse = params.multiWalletState.value.currentScanResponse
            val userWalletCreated = createUserWallet(scanResponse)
            // Validate wallet before saving
            // If something went wrong - start full reset flow
            if (hasWalletBackupError || !backupValidator.isValidFull(scanResponse.card)) {
                startFullResetFlow.emit(
                    userWalletCreated.copy(
                        scanResponse = scanResponse.updateScanResponseAfterBackup(),
                    ),
                )
                return@launch
            }

            val userWallet = when (params.parentParams.mode) {
                OnboardingMultiWalletComponent.Mode.Onboarding,
                OnboardingMultiWalletComponent.Mode.ContinueFinalize,
                is OnboardingMultiWalletComponent.Mode.AddressSync,
                -> {
                    saveWalletUseCase.invoke(
                        userWallet = userWalletCreated.copy(
                            scanResponse = scanResponse.updateScanResponseAfterBackup(),
                        ),
                        canOverride = true,
                        analyticsSource = AnalyticsParam.ScreensSources.Onboarding,
                    )
                    userWalletCreated
                }
                OnboardingMultiWalletComponent.Mode.AddBackup -> {
                    val userWallet = getUserWalletsUseCase.invokeSync()
                        .firstOrNull { userWallet ->
                            userWallet is UserWallet.Cold &&
                                userWallet.scanResponse.primaryCard?.cardId == scanResponse.primaryCard?.cardId
                        }
                        ?: userWalletCreated

                    updateWalletUseCase.invoke(
                        userWalletId = userWallet.walletId,
                        update = { wallet ->
                            wallet.requireColdWallet().copy(
                                scanResponse = scanResponse.updateScanResponseAfterBackup(),
                            )
                        },
                    )

                    userWallet
                }
                is OnboardingMultiWalletComponent.Mode.UpgradeHotWallet -> {
                    // the mark lives in the hot wallet's record, which the update below replaces with a cold one
                    val hasSocialBackup = isSocialBackupCompletedUseCase(userWalletCreated.walletId)
                    updateWalletUseCase.invoke(
                        userWalletId = userWalletCreated.walletId,
                        update = { hotUserWallet ->
                            val wallet = hotUserWallet.requireHotWallet()
                            userWalletCreated.copy(
                                name = wallet.name,
                                scanResponse = scanResponse
                                    .updateScanResponseAfterBackup()
                                    .updateWithHotWallet(wallet),
                            )
                        },
                    ).onRight {
                        launch(NonCancellable) {
                            runSuspendCatching { walletsRepository.upgradeWallet(userWalletCreated.walletId) }
                                .onFailure { TangemLogger.e("Failed to mark the wallet as upgraded", it) }
                        }
                        if (hasSocialBackup) {
                            launch(NonCancellable) { deleteSocialBackupAfterUpgrade(userWalletCreated.walletId) }
                        }
                    }.getOrElse {
                        error("Failed to upgrade to cold wallet. Error: $it")
                    }
                }
            }.requireColdWallet()

            if (hasRing) {
                walletsRepository.setHasWalletsWithRing(userWallet.walletId)
            }

            // save user wallet for manage tokens screen
            params.multiWalletState.update {
                it.copy(resultUserWallet = userWallet)
            }

            launch(NonCancellable) {
                syncWalletWithRemoteUseCase(userWalletId = userWallet.walletId)
            }

            // user wallet is fully created and saved, remove scan response from preferences
            // to prevent showing finalize screen dialog on next app start
            onboardingRepository.clearUnfinishedFinalizeOnboarding()

            cardRepository.finishCardActivation(
                cardId = scanResponse.card.cardId,
                hasBackupError = hasWalletBackupError,
            )
            backupServiceProvider.backupService.discardSavedBackup()
            offerToSaveAccessCode(primaryCard = scanResponse.card)
            onEvent.emit(MultiWalletFinalizeComponent.Event.ThreeBackupCardsAdded)
        }
    }

    // after an app restart mid-finalize the code is no longer in memory, so nothing is offered
    private suspend fun offerToSaveAccessCode(primaryCard: CardDTO) {
        if (!simpleRestoreExperiments.isAccessCodeScreensEnabled) return
        val accessCode = multiWalletState.value.accessCode?.accessCode ?: return
        val offerResult = accessCodePasswordSaver.offerToSave(
            cardId = primaryCard.cardId,
            isRing = isRing(primaryCard.batchId),
            accessCode = accessCode,
        )
        val saveResult = when (offerResult) {
            AccessCodeSaveResult.Saved -> SavePasswordRequested.SaveResult.Saved
            AccessCodeSaveResult.Dismissed -> SavePasswordRequested.SaveResult.Dismissed
            AccessCodeSaveResult.NotShown -> return
        }
        analyticsEventHandler.send(SavePasswordRequested(SavePasswordRequested.Trigger.Create, saveResult))
    }

    private suspend fun deleteSocialBackupAfterUpgrade(walletId: UserWalletId) {
        deleteSocialBackupAfterUpgradeUseCase(walletId).fold(
            ifLeft = { error ->
                TangemLogger.e("Failed to delete the social backup after upgrade: $error")
                analyticsEventHandler.send(WalletSettingsAnalyticEvents.SocialRecoveryDeletionError(error))
            },
            ifRight = { analyticsEventHandler.send(WalletSettingsAnalyticEvents.SocialRecoveryDeleted()) },
        )
    }

    /**
     * Reports every card of the wallet after one of them has been finalized: the finalized ones with the status and
     * curves the card itself returned, the remaining backup cards as still not backed up.
     */
    private fun reportFinalizedCard(role: WalletCardBackup.Role, card: CardDTO) {
        finalizedCards[role] = card
        reportCards()
    }

    private fun reportFailedCard(role: WalletCardBackup.Role, error: TangemError) {
        if (error is TangemSdkError.UserCancelled) return

        reportCards(
            failedRole = role,
            error = CardBackupError(code = error.code.toString(), message = error.toString()),
        )
    }

    private fun reportCards(failedRole: WalletCardBackup.Role? = null, error: CardBackupError? = null) {
        val scanResponse = multiWalletState.value.currentScanResponse
        // when the primary card was finalized in an earlier session, the scan response is all the app knows about it
        val primaryCard = finalizedCards[WalletCardBackup.Role.PRIMARY] ?: scanResponse.card

        val cards = buildList {
            add(CardBackupConverter.convert(card = primaryCard, role = WalletCardBackup.Role.PRIMARY))

            WalletCardsBackupReporter.BACKUP_ROLES.forEachIndexed { index, backupRole ->
                val finalizedCard = finalizedCards[backupRole]

                if (finalizedCard != null) {
                    add(CardBackupConverter.convert(card = finalizedCard, role = backupRole))
                } else {
                    notFinalizedBackupCard(index = index, role = backupRole)?.let(::add)
                }
            }
        }

        val reportedCards = cards.map { card ->
            if (card.role == failedRole) card.copy(backupStatus = CardBackupStatus.NO_BACKUP, error = error) else card
        }

        walletCardsBackupReporter.report(
            // the finalized primary card is what carries the wallet id: on the newest firmware the wallet appears on
            // the card only once the primary card is finalized
            scanResponse = scanResponse.copy(card = primaryCard),
            cards = reportedCards,
            usedSeed = scanResponse.usedSeedPhrase(),
        )
    }

    /**
     * A backup card that belongs to the backup but has not been finalized yet.
     *
     * Its public key is only known when the card was added in this session — after an app restart the app has the
     * card ids alone, and a card without a public key cannot be reported.
     */
    private fun notFinalizedBackupCard(index: Int, role: WalletCardBackup.Role): WalletCardBackup? {
        val cardId = backupCardIds.getOrNull(index) ?: return null
        val addedCard = listOfNotNull(params.backups.value.card2, params.backups.value.card3)
            .firstOrNull { it.cardId == cardId }
            ?: return null

        return CardBackupConverter.convert(
            cardId = cardId,
            cardPublicKey = addedCard.cardPublicKey,
            role = role,
            backupStatus = CardBackupStatus.NO_BACKUP,
        )
    }

    private suspend fun createUserWallet(scanResponse: ScanResponse): UserWallet.Cold {
        return requireNotNull(
            value = coldUserWalletBuilderFactory.create(scanResponse = scanResponse)
                .backupCardsIds(backupCardIds.toSet())
                .hasBackupError(hasWalletBackupError)
                .build(),
            lazyMessage = { "User wallet not created" },
        )
    }

    @Suppress("MagicNumber")
    private fun ScanResponse.updateScanResponseAfterBackup(): ScanResponse {
        val cardsCount = if (params.multiWalletState.value.isThreeCards) 2 else 1

        val card = card.copy(
            backupStatus = CardDTO.BackupStatus.Active(cardCount = cardsCount),
            isAccessCodeSet = true,
        )
        return copy(card = card)
    }

    private fun ScanResponse.updateWithHotWallet(hotWallet: UserWallet.Hot): ScanResponse {
        return copy(
            derivedKeys = derivedKeys + hotWallet.wallets?.associate {
                ByteArrayKey(it.publicKey) to ExtendedPublicKeysMap(it.derivedKeys)
            }.orEmpty(),
        )
    }

    private fun handleActivationError() {
        _uiState.update { st ->
            st.copy(
                dialog = resetCardDialog(
                    onConfirm = ::navigateToSupportScreen,
                    dismiss = { _uiState.update { it.copy(dialog = null) } },
                    onDismissButtonClick = ::resetCard,
                ),
            )
        }
    }

    private fun resetCard() {
        val scanResponse = params.parentParams.scanResponse

        modelScope.launch {
            tangemSdkManager.resetToFactorySettings(
                cardId = scanResponse.card.cardId,
                allowsRequestAccessCodeFromRepository = true,
            )
        }
    }

    private fun navigateToSupportScreen() {
        modelScope.launch {
            val cardInfo =
                getWalletMetaInfoUseCase(multiWalletState.value.currentScanResponse).getOrNull() ?: return@launch
            analyticsEventHandler.send(Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.Onboarding))
            sendFeedbackEmailUseCase(FeedbackEmailType.BackupProblem(cardInfo))
        }
    }

    private fun String.lastMasked(): String {
        val space = StringsSigns.NON_BREAKING_SPACE
        fun String.splitBySpace() = reversed().chunked(size = 4).joinToString(separator = "$space").reversed()
        val last4 = takeLast(n = 4).splitBySpace()
        val mask = "$space*$space*$space*$space"
        return mask + last4
    }

    private fun setLoading(isLoading: Boolean) {
        _uiState.update { it.copy(isButtonLoading = isLoading) }
    }

    inner class ResetCardsModelCallbacks : ResetCardsComponent.ModelCallbacks {

        override fun onCancel() {
            modelScope.launch {
                onEvent.emit(MultiWalletFinalizeComponent.Event.ExitFromFlow)
            }
        }

        override fun onComplete() {
            modelScope.launch {
                onboardingRepository.clearUnfinishedFinalizeOnboarding()
                backupServiceProvider.backupService.discardSavedBackup()
                onEvent.emit(MultiWalletFinalizeComponent.Event.ExitFromFlow)
            }
        }
    }
}