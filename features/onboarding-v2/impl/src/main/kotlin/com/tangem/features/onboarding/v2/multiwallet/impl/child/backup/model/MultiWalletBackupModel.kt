package com.tangem.features.onboarding.v2.multiwallet.impl.child.backup.model

import androidx.compose.runtime.Stable
import com.tangem.common.CompletionResult
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.models.ExceptionAnalyticsEvent
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.toWrappedList
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.card.repository.CardRepository
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ProductType
import com.tangem.domain.wallets.backup.CardBackupConverter
import com.tangem.domain.wallets.models.backup.WalletCardBackup
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent
import com.tangem.features.onboarding.v2.common.analytics.OnboardingEvent
import com.tangem.features.onboarding.v2.impl.R
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.multiwallet.impl.child.backup.MultiWalletBackupComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.child.backup.ui.backupCardAttestationFailedDialog
import com.tangem.features.onboarding.v2.multiwallet.impl.child.backup.ui.onlyOneBackupDeviceDialog
import com.tangem.features.onboarding.v2.multiwallet.impl.child.backup.ui.resetBackupCardDialog
import com.tangem.features.onboarding.v2.multiwallet.impl.child.backup.ui.state.MultiWalletBackupUM
import com.tangem.features.onboarding.v2.multiwallet.impl.common.WalletCardsBackupReporter
import com.tangem.features.onboarding.v2.multiwallet.impl.common.usedSeedPhrase
import com.tangem.sdk.api.BackupServiceProvider
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.sdk.extensions.localizedDescriptionRes
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class MultiWalletBackupModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val backupServiceProvider: BackupServiceProvider,
    private val cardSdkConfigRepository: CardSdkConfigRepository,
    private val tangemSdkManager: TangemSdkManager,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val analyticsExceptionHandler: AnalyticsExceptionHandler,
    private val uiMessageSender: UiMessageSender,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val cardRepository: CardRepository,
    private val walletCardsBackupReporter: WalletCardsBackupReporter,
) : Model() {

    @Suppress("UnusedPrivateMember")
    private val params = paramsContainer.require<MultiWalletChildParams>()
    private val scanResponse
        get() = params.multiWalletState.value.currentScanResponse
    private val backupService
        get() = backupServiceProvider.backupService

    private val state = MutableStateFlow(BackupState())

    private val _uiState = MutableStateFlow(
        when (scanResponse.productType) {
            ProductType.Wallet,
            ProductType.Wallet2,
            ProductType.Ring,
            -> getInitState()
            else -> error("Type: ${scanResponse.productType.name} is not supported!")
        },
    )

    val uiState: StateFlow<MultiWalletBackupUM> = _uiState
    val eventFlow = MutableSharedFlow<MultiWalletBackupComponent.Event>()

    init {
        // for wallet 1 this event is sent in Wallet1ChooseOptionModel
        if (scanResponse.productType == ProductType.Wallet2 || scanResponse.productType == ProductType.Ring) {
            analyticsEventHandler.send(OnboardingEvent.Backup.ScreenOpened())
        }

        analyticsEventHandler.send(OnboardingEvent.Backup.Started())

        // Clear any saved backup before starting the backup process
        // also clears the primary card if it was set
        backupService.discardSavedBackup()

        // Primary card from ScanTask or from the ScanPrimaryModel or from MultiWalletCreateWalletModel
        // always not null for this step
        val primaryCard = requireNotNull(scanResponse.primaryCard)
        backupService.setPrimaryCard(primaryCard)
    }

    private fun getInitState(): MultiWalletBackupUM {
        return MultiWalletBackupUM(
            title = resourceReference(R.string.onboarding_title_no_backup_cards),
            bodyText = resourceReference(R.string.onboarding_subtitle_no_backup_cards),
            isFinalizeButtonEnabled = false,
            isAddBackupButtonEnabled = true,
            isAddBackupButtonLoading = false,
            onAddBackupClick = ::addBackupCardWithService,
            onFinalizeButtonClick = ::onFinalizeClick,
        )
    }

    private fun setNumberOfBackupCards(number: Int) {
        // set state for adding backup cards and disable button if there is more than 2 backup cards
        _uiState.update { st ->
            when (number) {
                0 -> {
                    st.copy(
                        title = resourceReference(R.string.onboarding_title_no_backup_cards),
                        bodyText = resourceReference(R.string.onboarding_subtitle_no_backup_cards),
                        isAddBackupButtonEnabled = true,
                    )
                }
                1 -> {
                    modelScope.launch {
                        eventFlow.emit(MultiWalletBackupComponent.Event.OneDeviceAdded)
                    }
                    params.multiWalletState.update { it.copy(isThreeCards = false) }
                    st.copy(
                        title = resourceReference(R.string.onboarding_title_one_backup_card),
                        bodyText = resourceReference(R.string.onboarding_subtitle_one_backup_card),
                        isAddBackupButtonEnabled = true,
                        isFinalizeButtonEnabled = true,
                    )
                }
                2 -> {
                    modelScope.launch {
                        eventFlow.emit(MultiWalletBackupComponent.Event.TwoDeviceAdded)
                    }
                    params.multiWalletState.update { it.copy(isThreeCards = true) }
                    st.copy(
                        title = resourceReference(R.string.onboarding_title_two_backup_cards),
                        bodyText = resourceReference(R.string.onboarding_subtitle_two_backup_cards),
                        isAddBackupButtonEnabled = false,
                        isFinalizeButtonEnabled = true,
                    )
                }
                else -> st.copy(isAddBackupButtonEnabled = false)
            }
        }
    }

    private fun onFinalizeClick(fromDialog: Boolean = false) {
        when (state.value.numberOfBackupCards) {
            1 -> {
                params.multiWalletState.update { it.copy(isThreeCards = false) }

                if (fromDialog.not()) {
                    showOnlyOneBackupWarningDialog()
                    return
                }
            }
            2 -> {
                params.multiWalletState.update { it.copy(isThreeCards = true) }
            }
        }

        modelScope.launch { eventFlow.emit(MultiWalletBackupComponent.Event.Done) }

        analyticsEventHandler.send(OnboardingEvent.Backup.Finished(cardsCount = state.value.numberOfBackupCards + 1))
    }

    private fun showOnlyOneBackupWarningDialog() {
        _uiState.update { state ->
            state.copy(
                dialog = onlyOneBackupDeviceDialog(
                    onDismiss = { _uiState.update { it.copy(dialog = null) } },
                    onConfirm = { onFinalizeClick(fromDialog = true) },
                ),
            )
        }
    }

    private fun addBackupCardWithService() {
        _uiState.update { st ->
            st.copy(isAddBackupButtonLoading = true)
        }

        backupService.addBackupCard { result ->
            backupService.skipCompatibilityChecks = false
            cardSdkConfigRepository.sdk.config.filter.cardIdFilter = null

            _uiState.update { st ->
                st.copy(isAddBackupButtonLoading = false)
            }

            when (result) {
                is CompletionResult.Success -> {
                    state.update {
                        it.copy(addedCards = it.addedCards + CardDTO(result.data))
                    }

                    val backupCardInfo = MultiWalletChildParams.Backup.BackupCardInfo(
                        cardId = result.data.cardId,
                        cardPublicKey = result.data.cardPublicKey,
                        manufacturer = result.data.manufacturer,
                        firmwareVersion = result.data.firmwareVersion,
                    )
                    params.backups.update { currentState ->
                        currentState.copy(
                            card2 = if (state.value.numberOfBackupCards == 1) backupCardInfo else currentState.card2,
                            card3 = if (state.value.numberOfBackupCards == 2) backupCardInfo else currentState.card3,
                        )
                    }

                    reportAddedCards()

                    setNumberOfBackupCards(state.value.numberOfBackupCards)
                }
                is CompletionResult.Failure -> {
                    when (val error = result.error) {
                        is TangemSdkError.CardVerificationFailed -> showCardVerificationFailedDialog(error)
                        is TangemSdkError.BackupFailedNotEmptyWallets -> {
                            _uiState.update { st ->
                                st.copy(
                                    dialog = resetBackupCardDialog(
                                        onReset = { resetBackupCard(cardId = error.cardId) },
                                        onDismiss = {
                                            _uiState.update { it.copy(dialog = null) }
                                        },
                                        onDismissClick = {
                                            analyticsEventHandler.send(OnboardingEvent.Backup.ResetCancelEvent())
                                        },
                                    ),
                                )
                            }
                        }
                        is TangemSdkError.IssuerSignatureLoadingFailed -> {
                            _uiState.update { st ->
                                st.copy(
                                    dialog = backupCardAttestationFailedDialog(
                                        onDismiss = { _uiState.update { it.copy(dialog = null) } },
                                    ),
                                )
                            }
                        }
                        else -> analyticsExceptionHandler.sendException(ExceptionAnalyticsEvent(result.error))
                    }
                }
            }
        }
    }

    /**
     * Reports the primary card together with the backup cards added so far. Only cards the backup service accepted
     * get here, which is what makes them eligible for backup.
     */
    private fun reportAddedCards() {
        val primaryCard = CardBackupConverter.convert(
            card = scanResponse.card,
            role = WalletCardBackup.Role.PRIMARY,
        )
        val backupCards = state.value.addedCards.zip(WalletCardsBackupReporter.BACKUP_ROLES) { card, role ->
            CardBackupConverter.convert(card = card, role = role)
        }

        walletCardsBackupReporter.report(
            scanResponse = scanResponse,
            cards = listOf(primaryCard) + backupCards,
            usedSeed = scanResponse.usedSeedPhrase(),
        )
    }

    private fun showCardVerificationFailedDialog(error: TangemSdkError.CardVerificationFailed) {
        analyticsEventHandler.send(
            event = OnboardingAnalyticsEvent.Error.OfflineAttestationFailed(AnalyticsParam.ScreensSources.Backup),
        )

        val resource = error.localizedDescriptionRes()
        val resId = resource.resId ?: com.tangem.core.ui.R.string.common_unknown_error
        val resArgs = resource.args.map { it.value }

        uiMessageSender.send(
            message = Dialogs.cardVerificationFailed(
                errorDescription = resourceReference(id = resId, resArgs.toWrappedList()),
                onRequestSupport = {
                    modelScope.launch {
                        analyticsEventHandler.send(
                            Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.Onboarding),
                        )
                        sendFeedbackEmailUseCase(type = FeedbackEmailType.CardAttestationFailed)
                    }
                },
            ),
        )
    }

    private fun resetBackupCard(cardId: String) {
        analyticsEventHandler.send(OnboardingEvent.Backup.ResetPerformEvent())

        modelScope.launch {
            tangemSdkManager.resetToFactorySettings(
                cardId = cardId,
                allowsRequestAccessCodeFromRepository = false,
            )

            cardRepository.finishCardActivation(cardId)
        }
    }
}