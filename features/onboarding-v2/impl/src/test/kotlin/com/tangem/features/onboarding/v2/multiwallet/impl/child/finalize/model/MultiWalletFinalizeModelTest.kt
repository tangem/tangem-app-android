package com.tangem.features.onboarding.v2.multiwallet.impl.child.finalize.model

import com.tangem.common.CompletionResult
import com.tangem.common.card.Card
import com.tangem.common.card.FirmwareVersion
import com.tangem.common.core.TangemSdkError
import com.tangem.common.extensions.toHexString
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.card.BackupValidator
import com.tangem.domain.card.repository.CardRepository
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.onboarding.repository.OnboardingRepository
import arrow.core.left
import arrow.core.right
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.builder.ColdUserWalletBuilder
import com.tangem.domain.wallets.derivations.DerivationsHelper
import com.tangem.domain.wallets.models.backup.CardBackupError
import com.tangem.domain.wallets.models.backup.CardBackupStatus
import com.tangem.domain.wallets.models.backup.WalletCardBackup
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.domain.wallets.usecase.SyncWalletWithRemoteUseCase
import com.tangem.domain.wallets.usecase.UpdateWalletUseCase
import com.tangem.domain.sociallogin.models.SocialLoginError
import com.tangem.domain.sociallogin.usecase.DeleteSocialBackupAfterUpgradeUseCase
import com.tangem.domain.sociallogin.usecase.IsSocialBackupCompletedUseCase
import io.mockk.verify
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.features.onboarding.v2.common.analytics.OnboardingEvent
import com.tangem.features.onboarding.v2.common.analytics.OnboardingEvent.Backup.AccessCodeSource
import com.tangem.features.onboarding.v2.common.ui.CantLeaveBackupDialog
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.multiwallet.impl.child.finalize.MultiWalletFinalizeComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.child.finalize.ui.state.MultiWalletFinalizeUM
import com.tangem.features.onboarding.v2.multiwallet.impl.common.WalletCardsBackupReporter
import com.tangem.features.onboarding.v2.multiwallet.impl.model.OnboardingMultiWalletState
import com.tangem.operations.backup.BackupService
import com.tangem.sdk.api.AccessCodePasswordSaver
import com.tangem.sdk.api.AccessCodeSaveResult
import com.tangem.sdk.api.BackupServiceProvider
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested
import com.tangem.sdk.api.experiments.SimpleRestoreExperiments
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.test.core.ProvideTestModels

@OptIn(ExperimentalCoroutinesApi::class)
internal class MultiWalletFinalizeModelTest {

    private val backupServiceProvider: BackupServiceProvider = mockk()
    private val backupService: BackupService = mockk()
    private val tangemSdkManager: TangemSdkManager = mockk(relaxUnitFun = true)
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk()
    private val coldUserWalletBuilderFactory: ColdUserWalletBuilder.Factory = mockk()
    private val saveWalletUseCase: SaveWalletUseCase = mockk()
    private val getUserWalletsUseCase: GetWalletsUseCase = mockk()
    private val updateWalletUseCase: UpdateWalletUseCase = mockk()
    private val syncWalletWithRemoteUseCase: SyncWalletWithRemoteUseCase = mockk()
    private val cardRepository: CardRepository = mockk()
    private val onboardingRepository: OnboardingRepository = mockk(relaxUnitFun = true)
    private val walletsRepository: WalletsRepository = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val backupValidator: BackupValidator = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val walletCardsBackupReporter: WalletCardsBackupReporter = mockk(relaxUnitFun = true)
    private val derivationsHelper: DerivationsHelper = mockk(relaxUnitFun = true)
    private val deleteSocialBackupAfterUpgradeUseCase: DeleteSocialBackupAfterUpgradeUseCase = mockk(relaxed = true)
    private val isSocialBackupCompletedUseCase: IsSocialBackupCompletedUseCase = mockk()
    private val accessCodePasswordSaver: AccessCodePasswordSaver = mockk()
    private val simpleRestoreExperiments: SimpleRestoreExperiments = mockk()
    private val paramsContainer: ParamsContainer = mockk()

    private val coldUserWallet: UserWallet.Cold = mockk(relaxed = true) {
        every { walletId } returns UPGRADED_WALLET_ID
    }
    private val coldUserWalletBuilder: ColdUserWalletBuilder = mockk {
        every { backupCardsIds(any()) } returns this@mockk
        every { hasBackupError(any()) } returns this@mockk
        coEvery { build() } returns coldUserWallet
    }

    private val primaryCardDto: CardDTO = mockk {
        every { cardId } returns "primary-id-aaaa"
        every { batchId } returns NON_RING_BATCH_ID
        every { cardPublicKey } returns PRIMARY_CARD_PUBLIC_KEY
        every { backupStatus } returns CardDTO.BackupStatus.NoBackup
        every { wallets } returns emptyList()
        every { firmwareVersion } returns CardDTO.FirmwareVersion(
            major = 6,
            minor = 33,
            patch = 0,
            type = com.tangem.common.card.FirmwareVersion.FirmwareType.Release,
        )
    }

    private val scanResponse: ScanResponse = mockk {
        every { card } returns primaryCardDto
        every { copy(card = any()) } returns this@mockk
    }

    private val backupsFlow = MutableStateFlow(MultiWalletChildParams.Backup())

    private val multiWalletStateFlow = MutableStateFlow(
        OnboardingMultiWalletState(
            currentStep = OnboardingMultiWalletState.Step.Finalize,
            accessCode = null,
            isThreeCards = true,
            currentScanResponse = scanResponse,
            startFromFinalize = null,
            resultUserWallet = null,
        ),
    )

    private val parentParams: OnboardingMultiWalletComponent.Params = mockk {
        every { mode } returns OnboardingMultiWalletComponent.Mode.Onboarding
        every { scanResponse } returns this@MultiWalletFinalizeModelTest.scanResponse
    }

    private val params: MultiWalletChildParams = mockk {
        every { multiWalletState } returns multiWalletStateFlow
        every { parentParams } returns this@MultiWalletFinalizeModelTest.parentParams
        every { backups } returns backupsFlow
    }

    @BeforeEach
    fun setUp() {
        every { parentParams.mode } returns OnboardingMultiWalletComponent.Mode.Onboarding
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(startFromFinalize = null)
        every { paramsContainer.require<MultiWalletChildParams>() } returns params
        every { backupServiceProvider.backupService } returns backupService
        every { backupService.primaryCardId } returns "primary-id-aaaa"
        every { backupService.primaryCardBatchId } returns NON_RING_BATCH_ID
        every { backupService.backupCardIds } returns listOf("backup-1-bbbb", "backup-2-cccc")
        every { backupService.backupCardsBatchIds } returns listOf(NON_RING_BATCH_ID, NON_RING_BATCH_ID)
        every { backupService.currentState } returns BackupService.State.FinalizingPrimaryCard
        coEvery { onboardingRepository.saveUnfinishedFinalizeOnboarding(any()) } just Runs
        every { backupValidator.isValidBackupStatus(any()) } returns true
        every { simpleRestoreExperiments.isAccessCodeScreensEnabled } returns false
        coEvery { accessCodePasswordSaver.offerToSave(any(), any(), any()) } returns AccessCodeSaveResult.Saved
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(accessCode = null)
    }

    @Test
    fun `WHEN init AND startFromFinalize is null THEN no events emitted`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(startFromFinalize = null)

        val events = mutableListOf<MultiWalletFinalizeComponent.Event>()
        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect { events.add(it) } }
        advanceUntilIdle()

        Assertions.assertEquals(emptyList<MultiWalletFinalizeComponent.Event>(), events)
    }

    @Test
    fun `WHEN init AND startFromFinalize is ScanBackupFirstCard THEN OneBackupCardAdded emitted`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
        )

        val events = mutableListOf<MultiWalletFinalizeComponent.Event>()
        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect { events.add(it) } }
        advanceUntilIdle()

        Assertions.assertEquals(
            listOf(MultiWalletFinalizeComponent.Event.OneBackupCardAdded),
            events,
        )
    }

    @Test
    fun `WHEN init AND startFromFinalize is ScanBackupSecondCard THEN both events emitted in order`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupSecondCard,
        )

        val events = mutableListOf<MultiWalletFinalizeComponent.Event>()
        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect { events.add(it) } }
        advanceUntilIdle()

        Assertions.assertEquals(
            listOf(
                MultiWalletFinalizeComponent.Event.OneBackupCardAdded,
                MultiWalletFinalizeComponent.Event.TwoBackupCardsAdded,
            ),
            events,
        )
    }

    @Test
    fun `GIVEN startFromFinalize null AND non-Ring primary WHEN model is created THEN state is Primary non-Ring`() =
        runTest {
            multiWalletStateFlow.value = multiWalletStateFlow.value.copy(startFromFinalize = null)
            every { backupService.primaryCardBatchId } returns NON_RING_BATCH_ID

            val model = createModel(this)
            advanceUntilIdle()

            val state = model.uiState.value
            Assertions.assertEquals(MultiWalletFinalizeUM.Step.Primary, state.step)
            Assertions.assertEquals(true, state.shouldScanPrimary)
            Assertions.assertEquals(false, state.isRing)
            Assertions.assertEquals("primary-id-aaaa".lastMaskedExpected(), state.cardNumber)
        }

    @Test
    fun `GIVEN startFromFinalize ScanPrimaryCard AND Ring primary WHEN model is created THEN state is Primary Ring`() =
        runTest {
            multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
                startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanPrimaryCard,
            )
            every { backupService.primaryCardBatchId } returns RING_BATCH_ID_AC17

            val model = createModel(this)
            advanceUntilIdle()

            val state = model.uiState.value
            Assertions.assertEquals(MultiWalletFinalizeUM.Step.Primary, state.step)
            Assertions.assertEquals(true, state.shouldScanPrimary)
            Assertions.assertEquals(true, state.isRing)
        }

    @Test
    fun `GIVEN startFromFinalize ScanBackupFirstCard WHEN model is created THEN state is BackupDevice1`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
        )

        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect {} }
        advanceUntilIdle()

        val state = model.uiState.value
        Assertions.assertEquals(MultiWalletFinalizeUM.Step.BackupDevice1, state.step)
        Assertions.assertEquals(false, state.shouldScanPrimary)
        Assertions.assertEquals("backup-1-bbbb".lastMaskedExpected(), state.cardNumber)
    }

    @Test
    fun `GIVEN startFromFinalize ScanBackupSecondCard WHEN model is created THEN state is BackupDevice2`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupSecondCard,
        )

        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect {} }
        advanceUntilIdle()

        val state = model.uiState.value
        Assertions.assertEquals(MultiWalletFinalizeUM.Step.BackupDevice2, state.step)
        Assertions.assertEquals(false, state.shouldScanPrimary)
        Assertions.assertEquals("backup-2-cccc".lastMaskedExpected(), state.cardNumber)
    }

    @Test
    fun `GIVEN scanPrimary true WHEN onBack THEN onBackFlow emits Unit`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(startFromFinalize = null)

        val model = createModel(this)
        val received = mutableListOf<Unit>()
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onBackFlow.collect { received.add(it) } }
        advanceUntilIdle()

        model.onBack()
        advanceUntilIdle()

        Assertions.assertEquals(listOf(Unit), received)
        verify(exactly = 0) { uiMessageSender.send(CantLeaveBackupDialog) }
    }

    @Test
    fun `GIVEN scanPrimary false WHEN onBack THEN CantLeaveBackupDialog is sent`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
        )

        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect {} }
        advanceUntilIdle()

        model.onBack()
        advanceUntilIdle()

        verify { uiMessageSender.send(CantLeaveBackupDialog) }
    }

    @Test
    fun `GIVEN primary batchId is null WHEN onScanClick THEN proceedBackup is not called`() = runTest {
        every { backupService.primaryCardBatchId } returns null

        val model = createModel(this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify(exactly = 0) { backupService.proceedBackup(iconScanRes = any(), callback = any()) }
        verify(exactly = 0) { tangemSdkManager.changeProductType(any()) }
    }

    @Test
    fun `GIVEN non-Ring primary AND success WHEN onScanClick THEN state moves to BackupDevice1`() = runTest {
        every { backupService.primaryCardBatchId } returns NON_RING_BATCH_ID
        val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
        every {
            backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
        } just Runs

        val events = mutableListOf<MultiWalletFinalizeComponent.Event>()
        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect { events.add(it) } }
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify { tangemSdkManager.changeProductType(false) }
        verify { backupService.proceedBackup(iconScanRes = null, callback = any()) }

        callbackSlot.captured.invoke(CompletionResult.Success(mockk(relaxed = true)))
        advanceUntilIdle()

        verify { tangemSdkManager.clearProductType() }
        coVerify { onboardingRepository.saveUnfinishedFinalizeOnboarding(scanResponse = scanResponse) }

        val state = model.uiState.value
        Assertions.assertEquals(MultiWalletFinalizeUM.Step.BackupDevice1, state.step)
        Assertions.assertEquals(false, state.shouldScanPrimary)
        Assertions.assertEquals("backup-1-bbbb".lastMaskedExpected(), state.cardNumber)
        Assertions.assertEquals(false, state.isRing)
        Assertions.assertEquals(
            listOf(MultiWalletFinalizeComponent.Event.OneBackupCardAdded),
            events,
        )
    }

    @Test
    fun `GIVEN primary finalized WHEN onScanClick THEN primary card is reported with the card it returned`() =
        runTest {
            // Arrange
            backupsFlow.value = MultiWalletChildParams.Backup(card2 = addedBackupCard(cardId = "backup-1-bbbb"))
            val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
            every {
                backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
            } just Runs
            val finalizedPrimaryCard: Card = mockk(relaxed = true) {
                every { cardId } returns "primary-id-aaaa"
                every { cardPublicKey } returns PRIMARY_CARD_PUBLIC_KEY
                every { backupStatus } returns Card.BackupStatus.Active(cardsCount = 1)
            }

            val model = createModel(this)
            backgroundScope.launch(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                model.onEvent.collect {}
            }
            advanceUntilIdle()

            // Act
            model.uiState.value.onScanClick.invoke()
            advanceUntilIdle()
            callbackSlot.captured.invoke(CompletionResult.Success(finalizedPrimaryCard))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                walletCardsBackupReporter.report(
                    scanResponse = scanResponse,
                    cards = listOf(
                        WalletCardBackup(
                            cardId = "primary-id-aaaa",
                            cardPublicKey = PRIMARY_CARD_PUBLIC_KEY.toHexString(),
                            role = WalletCardBackup.Role.PRIMARY,
                            backupStatus = CardBackupStatus.ACTIVE,
                            curves = emptyList(),
                        ),
                        WalletCardBackup(
                            cardId = "backup-1-bbbb",
                            cardPublicKey = BACKUP_CARD_PUBLIC_KEY.toHexString(),
                            role = WalletCardBackup.Role.BACKUP_1,
                            backupStatus = CardBackupStatus.NO_BACKUP,
                            curves = emptyList(),
                        ),
                    ),
                    usedSeed = false,
                )
            }
        }

    @Test
    fun `GIVEN backup card finalized WHEN onScanClick THEN it is reported as backup1 next to the primary card`() =
        runTest {
            // Arrange
            multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
                startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
            )
            every { backupService.currentState } returns BackupService.State.FinalizingBackupCard(index = 1)
            val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
            every {
                backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
            } just Runs
            val finalizedBackupCard: Card = mockk(relaxed = true) {
                every { cardId } returns "backup-1-bbbb"
                every { cardPublicKey } returns BACKUP_CARD_PUBLIC_KEY
                every { backupStatus } returns Card.BackupStatus.Active(cardsCount = 1)
            }

            val model = createModel(this)
            backgroundScope.launch(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                model.onEvent.collect {}
            }
            advanceUntilIdle()

            // Act
            model.uiState.value.onScanClick.invoke()
            advanceUntilIdle()
            callbackSlot.captured.invoke(CompletionResult.Success(finalizedBackupCard))
            advanceUntilIdle()

            // Assert
            // the primary card was finalized in an earlier session, so it is reported as the scan response knows it
            verify(exactly = 1) {
                walletCardsBackupReporter.report(
                    scanResponse = scanResponse,
                    cards = listOf(
                        WalletCardBackup(
                            cardId = "primary-id-aaaa",
                            cardPublicKey = PRIMARY_CARD_PUBLIC_KEY.toHexString(),
                            role = WalletCardBackup.Role.PRIMARY,
                            backupStatus = CardBackupStatus.NO_BACKUP,
                            curves = emptyList(),
                        ),
                        WalletCardBackup(
                            cardId = "backup-1-bbbb",
                            cardPublicKey = BACKUP_CARD_PUBLIC_KEY.toHexString(),
                            role = WalletCardBackup.Role.BACKUP_1,
                            backupStatus = CardBackupStatus.ACTIVE,
                            curves = emptyList(),
                        ),
                    ),
                    usedSeed = false,
                )
            }
        }

    @Test
    fun `GIVEN primary finalize fails WHEN onScanClick THEN primary is reported as not backed up with the error`() =
        runTest {
            // Arrange
            backupsFlow.value = MultiWalletChildParams.Backup(card2 = addedBackupCard(cardId = "backup-1-bbbb"))
            val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
            every {
                backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
            } just Runs

            val model = createModel(this)
            advanceUntilIdle()

            // Act
            model.uiState.value.onScanClick.invoke()
            advanceUntilIdle()
            callbackSlot.captured.invoke(CompletionResult.Failure(TangemSdkError.TagLost()))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                walletCardsBackupReporter.report(
                    scanResponse = scanResponse,
                    cards = listOf(
                        WalletCardBackup(
                            cardId = "primary-id-aaaa",
                            cardPublicKey = PRIMARY_CARD_PUBLIC_KEY.toHexString(),
                            role = WalletCardBackup.Role.PRIMARY,
                            backupStatus = CardBackupStatus.NO_BACKUP,
                            curves = emptyList(),
                            error = CardBackupError(code = "10001", message = "10001: TagLost"),
                        ),
                        WalletCardBackup(
                            cardId = "backup-1-bbbb",
                            cardPublicKey = BACKUP_CARD_PUBLIC_KEY.toHexString(),
                            role = WalletCardBackup.Role.BACKUP_1,
                            backupStatus = CardBackupStatus.NO_BACKUP,
                            curves = emptyList(),
                        ),
                    ),
                    usedSeed = false,
                )
            }
        }

    @Test
    fun `GIVEN backup card finalize fails WHEN onScanClick THEN it is reported as not backed up with the error`() =
        runTest {
            // Arrange
            multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
                startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
            )
            backupsFlow.value = MultiWalletChildParams.Backup(card2 = addedBackupCard(cardId = "backup-1-bbbb"))
            every { backupService.currentState } returns BackupService.State.FinalizingBackupCard(index = 1)
            val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
            every {
                backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
            } just Runs

            val model = createModel(this)
            backgroundScope.launch(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                model.onEvent.collect {}
            }
            advanceUntilIdle()

            // Act
            model.uiState.value.onScanClick.invoke()
            advanceUntilIdle()
            callbackSlot.captured.invoke(CompletionResult.Failure(TangemSdkError.TagLost()))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                walletCardsBackupReporter.report(
                    scanResponse = scanResponse,
                    cards = listOf(
                        WalletCardBackup(
                            cardId = "primary-id-aaaa",
                            cardPublicKey = PRIMARY_CARD_PUBLIC_KEY.toHexString(),
                            role = WalletCardBackup.Role.PRIMARY,
                            backupStatus = CardBackupStatus.NO_BACKUP,
                            curves = emptyList(),
                        ),
                        WalletCardBackup(
                            cardId = "backup-1-bbbb",
                            cardPublicKey = BACKUP_CARD_PUBLIC_KEY.toHexString(),
                            role = WalletCardBackup.Role.BACKUP_1,
                            backupStatus = CardBackupStatus.NO_BACKUP,
                            curves = emptyList(),
                            error = CardBackupError(code = "10001", message = "10001: TagLost"),
                        ),
                    ),
                    usedSeed = false,
                )
            }
        }

    @Test
    fun `GIVEN user cancels finalize WHEN onScanClick THEN nothing is reported`() = runTest {
        // Arrange
        val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
        every {
            backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
        } just Runs

        val model = createModel(this)
        advanceUntilIdle()

        // Act
        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()
        callbackSlot.captured.invoke(CompletionResult.Failure(TangemSdkError.UserCancelled()))
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { walletCardsBackupReporter.report(any(), any(), any()) }
    }

    @Test
    fun `GIVEN Ring primary WHEN onScanClick THEN changeProductType is true and ring icon is used`() = runTest {
        every { backupService.primaryCardBatchId } returns RING_BATCH_ID_AC17
        every {
            backupService.proceedBackup(iconScanRes = any(), callback = any())
        } just Runs

        val model = createModel(this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify { tangemSdkManager.changeProductType(true) }
        verify {
            backupService.proceedBackup(
                iconScanRes = com.tangem.sdk.R.drawable.img_hand_scan_ring,
                callback = any(),
            )
        }
    }

    @Test
    fun `GIVEN primary AND failure WHEN onScanClick THEN state is unchanged AND no event emitted`() = runTest {
        every { backupService.primaryCardBatchId } returns NON_RING_BATCH_ID
        val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
        every {
            backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
        } just Runs

        val events = mutableListOf<MultiWalletFinalizeComponent.Event>()
        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect { events.add(it) } }
        advanceUntilIdle()
        val stateBefore = model.uiState.value

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()
        callbackSlot.captured.invoke(CompletionResult.Failure(TangemSdkError.UserCancelled()))
        advanceUntilIdle()

        verify { tangemSdkManager.clearProductType() }
        coVerify(exactly = 0) { onboardingRepository.saveUnfinishedFinalizeOnboarding(any()) }
        Assertions.assertEquals(stateBefore.step, model.uiState.value.step)
        Assertions.assertEquals(stateBefore.shouldScanPrimary, model.uiState.value.shouldScanPrimary)
        Assertions.assertEquals(emptyList<MultiWalletFinalizeComponent.Event>(), events)
    }

    @Test
    fun `GIVEN BackupDevice1 AND batchId null WHEN onScanClick THEN proceedBackup is not called`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
        )
        every { backupService.backupCardsBatchIds } returns emptyList()

        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect {} }
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify(exactly = 0) { backupService.proceedBackup(iconScanRes = any(), callback = any()) }
    }

    @Test
    fun `GIVEN BackupDevice1 AND failure WalletAlreadyCreated WHEN onScanClick THEN dialog is set`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
        )
        val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
        every {
            backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
        } just Runs

        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect {} }
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()
        callbackSlot.captured.invoke(CompletionResult.Failure(TangemSdkError.WalletAlreadyCreated()))
        advanceUntilIdle()

        Assertions.assertNotNull(model.uiState.value.dialog)
        verify { tangemSdkManager.clearProductType() }
    }

    @Test
    fun `GIVEN BackupDevice1 AND failure other error WHEN onScanClick THEN no dialog is set`() = runTest {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
        )
        val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
        every {
            backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
        } just Runs

        val model = createModel(this)
        backgroundScope.launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) { model.onEvent.collect {} }
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()
        callbackSlot.captured.invoke(CompletionResult.Failure(TangemSdkError.UserCancelled()))
        advanceUntilIdle()

        Assertions.assertNull(model.uiState.value.dialog)
        verify { tangemSdkManager.clearProductType() }
    }

    @Test
    fun `GIVEN BackupDevice1 AND success AND not Finished WHEN onScanClick THEN state moves to BackupDevice2`() =
        runTest {
            multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
                startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
            )
            every { backupService.currentState } returns BackupService.State.FinalizingBackupCard(index = 1)
            every { backupValidator.isValidBackupStatus(any()) } returns true

            val card: Card = mockk(relaxed = true)
            val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
            every {
                backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
            } just Runs

            val events = mutableListOf<MultiWalletFinalizeComponent.Event>()
            val model = createModel(this)
            backgroundScope.launch(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                model.onEvent.collect { events.add(it) }
            }
            advanceUntilIdle()

            model.uiState.value.onScanClick.invoke()
            advanceUntilIdle()
            callbackSlot.captured.invoke(CompletionResult.Success(card))
            advanceUntilIdle()

            val state = model.uiState.value
            Assertions.assertEquals(MultiWalletFinalizeUM.Step.BackupDevice2, state.step)
            Assertions.assertEquals("backup-2-cccc".lastMaskedExpected(), state.cardNumber)
            Assertions.assertTrue(events.contains(MultiWalletFinalizeComponent.Event.TwoBackupCardsAdded))
        }

    @Test
    fun `GIVEN hot wallet upgrade WHEN backup finishes THEN social recovery is cleared after the upgrade`() =
        runTest {
            // Arrange
            arrangeHotWalletUpgrade()
            coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs

            // Act
            finishBackupAsUpgrade()

            // Assert — the mark is read while the record is still hot, the file deleted once it is replaced
            coVerifyOrder {
                isSocialBackupCompletedUseCase(UPGRADED_WALLET_ID)
                updateWalletUseCase.invoke(eq(UPGRADED_WALLET_ID), any())
                deleteSocialBackupAfterUpgradeUseCase(UPGRADED_WALLET_ID)
            }
        }

    @Test
    fun `GIVEN no social backup WHEN backup finishes as upgrade THEN social backup is not touched`() = runTest {
        // Arrange — also the answer with the social login toggle off
        arrangeHotWalletUpgrade()
        coEvery { isSocialBackupCompletedUseCase(UPGRADED_WALLET_ID) } returns false
        coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs

        // Act
        finishBackupAsUpgrade()

        // Assert
        coVerify(exactly = 0) { deleteSocialBackupAfterUpgradeUseCase(any()) }
        verify(exactly = 0) {
            analyticsEventHandler.send(ofType<WalletSettingsAnalyticEvents.SocialRecoveryDeleted>())
        }
    }

    @Test
    fun `GIVEN the social backup file deleted WHEN backup finishes THEN the deletion is reported`() = runTest {
        // Arrange
        arrangeHotWalletUpgrade()
        coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs
        coEvery { deleteSocialBackupAfterUpgradeUseCase(UPGRADED_WALLET_ID) } returns Unit.right()

        // Act
        finishBackupAsUpgrade()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(ofType<WalletSettingsAnalyticEvents.SocialRecoveryDeleted>())
        }
    }

    @Test
    fun `GIVEN the social backup cannot be deleted WHEN backup finishes THEN the error is reported`() = runTest {
        // Arrange
        arrangeHotWalletUpgrade()
        coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs
        coEvery { deleteSocialBackupAfterUpgradeUseCase(UPGRADED_WALLET_ID) } returns
            SocialLoginError.BackupNotFound.left()

        // Act
        finishBackupAsUpgrade()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                WalletSettingsAnalyticEvents.SocialRecoveryDeletionError(SocialLoginError.BackupNotFound),
            )
        }
        verify(exactly = 0) {
            analyticsEventHandler.send(ofType<WalletSettingsAnalyticEvents.SocialRecoveryDeleted>())
        }
    }

    @Test
    fun `GIVEN marking the wallet as upgraded fails WHEN backup finishes THEN the social backup is still deleted`() =
        runTest {
            // Arrange — the hot keys are already gone, the file must not outlive them
            arrangeHotWalletUpgrade()
            coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } throws IllegalStateException("boom")

            // Act
            finishBackupAsUpgrade()

            // Assert
            coVerify(exactly = 1) { deleteSocialBackupAfterUpgradeUseCase(UPGRADED_WALLET_ID) }
        }

    @Test
    fun `GIVEN access code screens experiment on AND access code set WHEN backup finishes THEN saving the code is offered`() =
        runTest {
            // Arrange
            arrangeHotWalletUpgrade()
            coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs
            every { simpleRestoreExperiments.isAccessCodeScreensEnabled } returns true
            multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
                accessCode = OnboardingMultiWalletState.AccessCode(ACCESS_CODE),
            )

            // Act
            finishBackupAsUpgrade()

            // Assert
            coVerifyOrder {
                backupService.discardSavedBackup()
                accessCodePasswordSaver.offerToSave(
                    cardId = "primary-id-aaaa",
                    isRing = false,
                    accessCode = ACCESS_CODE,
                )
            }
        }

    @Test
    fun `GIVEN a ring primary WHEN backup finishes THEN the code is offered for a ring`() = runTest {
        // Arrange
        arrangeHotWalletUpgrade()
        coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs
        every { simpleRestoreExperiments.isAccessCodeScreensEnabled } returns true
        every { primaryCardDto.batchId } returns RING_BATCH_ID_AC17
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            accessCode = OnboardingMultiWalletState.AccessCode(ACCESS_CODE),
        )

        // Act
        finishBackupAsUpgrade()

        // Assert
        coVerify {
            accessCodePasswordSaver.offerToSave(
                cardId = "primary-id-aaaa",
                isRing = true,
                accessCode = ACCESS_CODE,
            )
        }
    }

    @Test
    fun `GIVEN access code screens experiment off WHEN backup finishes THEN saving the code is not offered`() = runTest {
        // Arrange
        arrangeHotWalletUpgrade()
        coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            accessCode = OnboardingMultiWalletState.AccessCode(ACCESS_CODE),
        )

        // Act
        finishBackupAsUpgrade()

        // Assert
        coVerify(exactly = 0) { accessCodePasswordSaver.offerToSave(any(), any(), any()) }
    }

    @Test
    fun `GIVEN no access code in the state WHEN backup finishes THEN saving the code is not offered`() = runTest {
        // Arrange
        arrangeHotWalletUpgrade()
        coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs
        every { simpleRestoreExperiments.isAccessCodeScreensEnabled } returns true

        // Act
        finishBackupAsUpgrade()

        // Assert
        coVerify(exactly = 0) { accessCodePasswordSaver.offerToSave(any(), any(), any()) }
    }

    private fun arrangeHotWalletUpgrade() {
        multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
            startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
        )
        every { parentParams.mode } returns OnboardingMultiWalletComponent.Mode.UpgradeHotWallet(UPGRADED_WALLET_ID)
        every { backupValidator.isValidFull(any()) } returns true
        every { backupService.currentState } returns BackupService.State.Finished
        every { coldUserWalletBuilderFactory.create(any()) } returns coldUserWalletBuilder
        coEvery { isSocialBackupCompletedUseCase(UPGRADED_WALLET_ID) } returns true
        coEvery { deleteSocialBackupAfterUpgradeUseCase(UPGRADED_WALLET_ID) } returns Unit.right()
        coEvery { updateWalletUseCase.invoke(eq(UPGRADED_WALLET_ID), any()) } returns coldUserWallet.right()
        coEvery { syncWalletWithRemoteUseCase(any()) } returns mockk(relaxed = true)
        coEvery { cardRepository.finishCardActivation(any(), any()) } just Runs
        every { backupService.discardSavedBackup() } just Runs
    }

    private fun TestScope.finishBackupAsUpgrade() {
        val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
        every {
            backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot))
        } just Runs

        val model = createModel(this)
        backgroundScope.launch(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            model.onEvent.collect {}
        }
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()
        // below v8, so finalizing does not pull the scan response through the derivation update
        val finalizedCard: Card = mockk(relaxed = true) {
            every { firmwareVersion } returns FirmwareVersion(major = 6, minor = 33)
        }
        callbackSlot.captured.invoke(CompletionResult.Success(finalizedCard))
        advanceUntilIdle()
    }

    private fun String.lastMaskedExpected(): String {
        val space = ' '
        val last4 = takeLast(4)
        return "$space*$space*$space*$space$last4"
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccessCodeSetEvent {

        @BeforeEach
        fun resetAnalytics() {
            clearMocks(analyticsEventHandler, answers = false)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN mode WHEN primary card is finalized THEN access code set is sent with its source`(
            model: SourceModel,
        ) = runTest {
            // Arrange
            every { parentParams.mode } returns model.mode
            val callback = captureProceedBackup()
            createModel(this).uiState.value.onScanClick.invoke()
            advanceUntilIdle()

            // Act
            callback.captured.invoke(CompletionResult.Success(mockk(relaxed = true)))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    eq(OnboardingEvent.Backup.AccessCodeSet(model.expectedSource)),
                )
            }
        }

        @Test
        fun `GIVEN primary card WHEN finalize fails THEN access code set is not sent`() = runTest {
            // Arrange
            val callback = captureProceedBackup()
            createModel(this).uiState.value.onScanClick.invoke()
            advanceUntilIdle()

            // Act
            callback.captured.invoke(CompletionResult.Failure(TangemSdkError.UserCancelled()))
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<OnboardingEvent.Backup.AccessCodeSet>()) }
        }

        @Test
        fun `GIVEN backup card WHEN it is finalized THEN access code set is not sent`() = runTest {
            // Arrange
            multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
                startFromFinalize = OnboardingMultiWalletState.FinalizeStage.ScanBackupFirstCard,
            )
            every { backupService.currentState } returns BackupService.State.FinalizingBackupCard(index = 1)
            val callback = captureProceedBackup()
            createModel(this).uiState.value.onScanClick.invoke()
            advanceUntilIdle()

            // Act
            callback.captured.invoke(CompletionResult.Success(mockk(relaxed = true)))
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<OnboardingEvent.Backup.AccessCodeSet>()) }
        }

        private fun captureProceedBackup(): CapturingSlot<(CompletionResult<Card>) -> Unit> {
            val callbackSlot = slot<(CompletionResult<Card>) -> Unit>()
            every { backupService.proceedBackup(iconScanRes = null, callback = capture(callbackSlot)) } just Runs
            return callbackSlot
        }

        private fun provideTestModels() = listOf(
            SourceModel(OnboardingMultiWalletComponent.Mode.Onboarding, AccessCodeSource.Onboarding),
            SourceModel(OnboardingMultiWalletComponent.Mode.AddBackup, AccessCodeSource.WalletSettingsBackup),
            SourceModel(OnboardingMultiWalletComponent.Mode.ContinueFinalize, AccessCodeSource.Onboarding),
            SourceModel(
                mode = OnboardingMultiWalletComponent.Mode.UpgradeHotWallet(UPGRADED_WALLET_ID),
                expectedSource = AccessCodeSource.Onboarding,
            ),
        )
    }

    data class SourceModel(val mode: OnboardingMultiWalletComponent.Mode, val expectedSource: AccessCodeSource)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SavePasswordRequestedEvent {

        @BeforeEach
        fun arrangeOffer() {
            clearMocks(analyticsEventHandler, answers = false)
            arrangeHotWalletUpgrade()
            coEvery { walletsRepository.upgradeWallet(UPGRADED_WALLET_ID) } just Runs
            every { simpleRestoreExperiments.isAccessCodeScreensEnabled } returns true
            multiWalletStateFlow.value = multiWalletStateFlow.value.copy(
                accessCode = OnboardingMultiWalletState.AccessCode(ACCESS_CODE),
            )
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the user answers the save prompt WHEN backup finishes THEN save password requested is sent`(
            model: SaveResultModel,
        ) = runTest {
            // Arrange
            coEvery { accessCodePasswordSaver.offerToSave(any(), any(), any()) } returns model.offerResult

            // Act
            finishBackupAsUpgrade()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    eq(SavePasswordRequested(SavePasswordRequested.Trigger.Create, model.expectedResult)),
                )
            }
        }

        @Test
        fun `GIVEN the save prompt was not shown WHEN backup finishes THEN save password requested is not sent`() =
            runTest {
                // Arrange
                coEvery { accessCodePasswordSaver.offerToSave(any(), any(), any()) } returns
                    AccessCodeSaveResult.NotShown

                // Act
                finishBackupAsUpgrade()

                // Assert
                verify(exactly = 0) { analyticsEventHandler.send(ofType<SavePasswordRequested>()) }
            }

        private fun provideTestModels() = listOf(
            SaveResultModel(AccessCodeSaveResult.Saved, SavePasswordRequested.SaveResult.Saved),
            SaveResultModel(AccessCodeSaveResult.Dismissed, SavePasswordRequested.SaveResult.Dismissed),
        )
    }

    data class SaveResultModel(
        val offerResult: AccessCodeSaveResult,
        val expectedResult: SavePasswordRequested.SaveResult,
    )

    private fun createModel(testScope: TestScope): MultiWalletFinalizeModel {
        return MultiWalletFinalizeModel(
            paramsContainer = paramsContainer,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            backupServiceProvider = backupServiceProvider,
            tangemSdkManager = tangemSdkManager,
            getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            coldUserWalletBuilderFactory = coldUserWalletBuilderFactory,
            saveWalletUseCase = saveWalletUseCase,
            getUserWalletsUseCase = getUserWalletsUseCase,
            updateWalletUseCase = updateWalletUseCase,
            syncWalletWithRemoteUseCase = syncWalletWithRemoteUseCase,
            cardRepository = cardRepository,
            onboardingRepository = onboardingRepository,
            walletsRepository = walletsRepository,
            uiMessageSender = uiMessageSender,
            backupValidator = backupValidator,
            analyticsEventHandler = analyticsEventHandler,
            walletCardsBackupReporter = walletCardsBackupReporter,
            derivationsHelper = derivationsHelper,
            deleteSocialBackupAfterUpgradeUseCase = deleteSocialBackupAfterUpgradeUseCase,
            isSocialBackupCompletedUseCase = isSocialBackupCompletedUseCase,
            accessCodePasswordSaver = accessCodePasswordSaver,
            simpleRestoreExperiments = simpleRestoreExperiments,
        )
    }

    private fun addedBackupCard(cardId: String) = MultiWalletChildParams.Backup.BackupCardInfo(
        cardId = cardId,
        cardPublicKey = BACKUP_CARD_PUBLIC_KEY,
        manufacturer = mockk(),
        firmwareVersion = mockk(),
    )

    private companion object {
        private const val ACCESS_CODE = "1234"
        private val PRIMARY_CARD_PUBLIC_KEY = byteArrayOf(0x01, 0x02)
        private val BACKUP_CARD_PUBLIC_KEY = byteArrayOf(0x0A, 0x0B)
        private const val NON_RING_BATCH_ID = "AC02"
        private const val RING_BATCH_ID_AC17 = "AC17"
        private val UPGRADED_WALLET_ID = UserWalletId("0a0b")
    }
}