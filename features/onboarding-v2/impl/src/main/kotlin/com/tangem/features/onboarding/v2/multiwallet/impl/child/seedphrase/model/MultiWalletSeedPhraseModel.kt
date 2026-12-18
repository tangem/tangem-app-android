package com.tangem.features.onboarding.v2.multiwallet.impl.child.seedphrase.model

import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import com.tangem.common.CompletionResult
import com.tangem.common.TangemBlogUrlBuilder
import com.tangem.common.core.TangemError
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.crypto.bip39.Mnemonic
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.card.repository.CardRepository
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.wallets.backup.CardBackupConverter
import com.tangem.domain.wallets.models.backup.WalletCardBackup
import com.tangem.domain.wallets.usecase.IsWalletAlreadySavedUseCase
import com.tangem.features.hotwallet.MnemonicRepository
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents.WalletCreationType
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent
import com.tangem.features.onboarding.v2.common.ui.OnboardingDialogUM
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.multiwallet.impl.child.seedphrase.model.builder.GenerateSeedPhraseUiStateBuilder
import com.tangem.features.onboarding.v2.multiwallet.impl.child.seedphrase.model.builder.ImportSeedPhraseUiStateBuilder
import com.tangem.features.onboarding.v2.multiwallet.impl.child.seedphrase.model.builder.SeedPhraseCheckUiStateBuilder
import com.tangem.features.onboarding.v2.multiwallet.impl.child.seedphrase.ui.state.MultiWalletSeedPhraseUM
import com.tangem.features.onboarding.v2.multiwallet.impl.common.WalletCardsBackupReporter
import com.tangem.features.onboarding.v2.multiwallet.impl.common.ui.resetCardDialog
import com.tangem.hot.sdk.exception.PassphraseNulCharacterException
import com.tangem.hot.sdk.exception.PassphraseTooLongException
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// =============================================
// | DON'T FIXME  !!! MODIFY WITH CAUTION !!!  |
// =============================================
@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class MultiWalletSeedPhraseModel @Inject constructor(
    private val tangemBlogUrlBuilder: TangemBlogUrlBuilder,
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val mnemonicRepository: MnemonicRepository,
    private val urlOpener: UrlOpener,
    private val tangemSdkManager: TangemSdkManager,
    private val cardRepository: CardRepository,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val analyticsHandler: AnalyticsEventHandler,
    private val isWalletAlreadySavedUseCase: IsWalletAlreadySavedUseCase,
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val appsFlyerRepository: AppsFlyerRepository,
    private val walletCardsBackupReporter: WalletCardsBackupReporter,
) : Model() {

    private val params = paramsContainer.require<MultiWalletChildParams>()
    private val multiWalletState get() = params.multiWalletState
    private val state = MutableStateFlow(getInitialSeedPhraseState())
    private val _uiState = MutableStateFlow(getInitialUIState())

    private val generateSeedPhraseUiStateBuilder = GenerateSeedPhraseUiStateBuilder(
        updateUiState = { block -> updateUiStateSpecific(block) },
        onContinue = ::openWordsCheck,

        // =============================================
        // | DON'T FIXME  !!! MODIFY WITH CAUTION !!!  |
        // =============================================
        changeGeneratedWordsType = { newType ->
            state.update { st -> st.copy(generatedWordsType = newType) }
        },
        // =============================================
    )

    private val seedPhraseCheckUiStateBuilder = SeedPhraseCheckUiStateBuilder(
        currentState = { state.value },
        currentUiState = { _uiState.value },
        updateUiState = { block -> updateUiStateSpecific(block) },
        readyToImport = { ready -> state.update { it.copy(isReadyToImport = ready) } },

        // =============================================
        // | DON'T FIXME  !!! MODIFY WITH CAUTION !!!  |
        // =============================================
        importWallet = importWallet@{
            importWallet(
                mnemonic = when (state.value.generatedWordsType) {
                    GeneratedWordsType.Words12 -> state.value.generatedWords12 ?: return@importWallet
                    GeneratedWordsType.Words24 -> state.value.generatedWords24 ?: return@importWallet
                },
                passphrase = null,
                generatedSeedPhrase = true,
            )
        },
        // =============================================
    )

    private val importSeedPhraseUiStateBuilder = ImportSeedPhraseUiStateBuilder(
        modelScope = modelScope,
        mnemonicRepository = mnemonicRepository,
        updateUiState = { block -> updateUiStateSpecific(block) },
        readyToImport = { ready -> state.update { it.copy(isReadyToImport = ready) } },
        importWallet = { mnemonic, passphrase ->
            analyticsEventHandler.send(OnboardingAnalyticsEvent.SeedPhrase.ButtonImport())
            importWallet(
                mnemonic = mnemonic,
                passphrase = passphrase,
                generatedSeedPhrase = false,
            )
        },
    )

    val uiState = _uiState.asStateFlow()
    val onDone = MutableSharedFlow<Unit>()
    val navigateBack = MutableSharedFlow<Unit>()

    fun onBack() {
        when (_uiState.value) {
            is MultiWalletSeedPhraseUM.Start -> {
                modelScope.launch { navigateBack.emit(Unit) }
            }
            is MultiWalletSeedPhraseUM.Import,
            is MultiWalletSeedPhraseUM.GenerateSeedPhrase,
            -> {
                _uiState.value = getInitialUIState()
                state.value = getInitialSeedPhraseState()
            }
            is MultiWalletSeedPhraseUM.GeneratedWordsCheck -> {
                openGeneratedSeedPhrase()
            }
        }
    }

    private fun getInitialSeedPhraseState(): SeedPhraseState {
        return SeedPhraseState(
            generatedWords12 = null,
            generatedWords24 = null,
            generatedWordsType = GeneratedWordsType.Words12,
            isReadyToImport = false,
        )
    }

    private fun getInitialUIState(): MultiWalletSeedPhraseUM {
        return MultiWalletSeedPhraseUM.Start(
            onImportSeedPhraseClicked = {
                analyticsEventHandler.send(OnboardingAnalyticsEvent.SeedPhrase.ButtonImportWallet())
                openImportSeedPhrase()
            },
            onGenerateSeedPhraseClicked = {
                generateSeedPhrase()
                openGeneratedSeedPhrase()
            },
            onLearnMoreClicked = {
                modelScope.launch {
                    urlOpener.openUrl(
                        tangemBlogUrlBuilder.build(TangemBlogUrlBuilder.Post.SeedPhraseRiskySolution),
                    )
                }
            },
        )
    }

    private fun openGeneratedSeedPhrase() {
        val words12 = state.value.generatedWords12 ?: return
        val words24 = state.value.generatedWords24 ?: return

        _uiState.value = generateSeedPhraseUiStateBuilder.getState(
            generatedWords12 = words12,
            generatedWords24 = words24,
            option = state.value.generatedWordsType,
        )
    }

    private fun openWordsCheck() {
        _uiState.value = seedPhraseCheckUiStateBuilder.getState()
    }

    private fun openImportSeedPhrase() {
        analyticsEventHandler.send(OnboardingAnalyticsEvent.SeedPhrase.ImportSeedPhraseScreenOpened())
        _uiState.value = importSeedPhraseUiStateBuilder.getState()
    }

    private fun generateSeedPhrase() {
        val words12 = mnemonicRepository.generateMnemonic(MnemonicRepository.MnemonicType.Words12)
        val words24 = mnemonicRepository.generateMnemonic(MnemonicRepository.MnemonicType.Words24)

        state.update { state ->
            state.copy(
                generatedWords12 = words12,
                generatedWords24 = words24,
            )
        }
    }

    // =============================================
    // | DON'T FIXME  !!! MODIFY WITH CAUTION !!!  |
    // =============================================
    private fun importWallet(mnemonic: Mnemonic, passphrase: String?, generatedSeedPhrase: Boolean) {
        val currentState = state.value
        if (currentState.isReadyToImport.not()) return

        val scanResponse = params.parentParams.scanResponse

        modelScope.launch {
            val isWalletAlreadySaved = isWalletAlreadySavedUseCase
                .invoke(mnemonic = mnemonic, passphrase = passphrase)
                .getOrElse { false }

            if (isWalletAlreadySaved) {
                uiMessageSender.send(
                    SnackbarMessage(resourceReference(R.string.hw_import_seed_phrase_already_imported)),
                )
                return@launch
            }

            val result = tangemSdkManager.importWallet(
                scanResponse = scanResponse,
                mnemonic = mnemonic.mnemonicComponents.joinToString(" "),
                passphrase = passphrase,
                shouldReset = false,
            )

            when (result) {
                is CompletionResult.Success -> {
                    val updatedScanResponse = multiWalletState.value.currentScanResponse.copy(
                        card = result.data.card,
                        derivedKeys = result.data.derivedKeys,
                        primaryCard = result.data.primaryCard,
                    )

                    analyticsHandler.send(
                        OnboardingAnalyticsEvent.CreateWallet.WalletCreatedSuccessfully(
                            creationType = if (generatedSeedPhrase) {
                                WalletCreationType.NewSeed
                            } else {
                                WalletCreationType.SeedImport
                            },
                            seedPhraseLength = mnemonic.mnemonicComponents.size,
                            passPhraseState = if (passphrase.isNullOrBlank()) {
                                AnalyticsParam.EmptyFull.Empty
                            } else {
                                AnalyticsParam.EmptyFull.Full
                            },
                            referralId = appsFlyerRepository.getConversionData()?.refcode,
                        ),
                    )

                    multiWalletState.update {
                        it.copy(currentScanResponse = updatedScanResponse)
                    }

                    cardRepository.startCardActivation(cardId = result.data.card.cardId)

                    walletCardsBackupReporter.report(
                        scanResponse = updatedScanResponse,
                        cards = listOf(
                            CardBackupConverter.convert(
                                card = updatedScanResponse.card,
                                role = WalletCardBackup.Role.PRIMARY,
                            ),
                        ),
                        usedSeed = true,
                    )

                    onDone.emit(Unit)
                }
                is CompletionResult.Failure -> {
                    if (result.error is TangemSdkError.WalletAlreadyCreated) {
                        // show should reset dialog
                        handleActivationError()
                    } else {
                        showPassphraseErrorIfNeeded(result.error)
                    }
                }
            }
        }
    }
    // =============================================

    /**
     * The passphrase is rejected by the SDK manager before the card session starts (the card itself has no
     * length limit, but a wallet the mobile wallet cannot reproduce would break the upgrade between them),
     * so the failure arrives without any NFC dialog having been shown — surface it here.
     */
    private fun showPassphraseErrorIfNeeded(error: TangemError) {
        val message = when (val cause = (error as? TangemSdkError.ExceptionError)?.cause) {
            is PassphraseTooLongException -> resourceReference(
                R.string.hw_import_seed_phrase_passphrase_too_long,
                wrappedList(cause.maxByteCount),
            )
            is PassphraseNulCharacterException -> resourceReference(R.string.common_unknown_error)
            else -> return
        }

        uiMessageSender.send(DialogMessage(message))
    }

    private fun handleActivationError() {
        updateDialog(
            resetCardDialog(
                onConfirm = ::navigateToSupportScreen,
                dismiss = { updateDialog(null) },
                onDismissButtonClick = ::resetCard,
            ),
        )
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

    fun navigateToSupportScreen() {
        modelScope.launch {
            val cardInfo =
                getWalletMetaInfoUseCase(multiWalletState.value.currentScanResponse).getOrNull() ?: return@launch
            analyticsHandler.send(Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.Onboarding))
            sendFeedbackEmailUseCase(FeedbackEmailType.DirectUserRequest(cardInfo))
        }
    }

    private fun updateDialog(dialog: OnboardingDialogUM?) {
        _uiState.update { st ->
            when (st) {
                is MultiWalletSeedPhraseUM.GeneratedWordsCheck -> st.copy(dialog = dialog)
                is MultiWalletSeedPhraseUM.Import -> st.copy(dialog = dialog)
                else -> st
            }
        }
    }

    private inline fun <reified T : MultiWalletSeedPhraseUM> updateUiStateSpecific(block: (T) -> T) {
        _uiState.update { state ->
            if (state !is T) return@update state
            block(state)
        }
    }
}