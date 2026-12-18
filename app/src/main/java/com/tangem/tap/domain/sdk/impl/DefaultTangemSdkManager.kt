package com.tangem.tap.domain.sdk.impl

import android.content.res.Resources
import androidx.annotation.DrawableRes
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.Message
import com.tangem.TangemSdk
import com.tangem.common.*
import com.tangem.common.authentication.keystore.KeystoreManager
import com.tangem.common.core.*
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.common.extensions.hexToBytes
import com.tangem.common.services.secure.AccessCodeRepository
import com.tangem.common.services.secure.CardAccessTokensRepository
import com.tangem.common.services.secure.SecureStorage
import com.tangem.core.analytics.api.AnalyticsErrorHandler
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.res.getStringSafe
import com.tangem.crypto.bip39.DefaultMnemonic
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.crypto.hdWallet.bip32.ExtendedPublicKey
import com.tangem.data.wallets.cold.UserWalletIdPreflightReadFilter
import com.tangem.domain.card.common.TwinCardNumber
import com.tangem.domain.card.common.TwinsHelper
import com.tangem.domain.card.common.tangempay.TangemPayUtilities
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.card.repository.CardRepository
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tangempay.WithdrawalSignatureResult
import com.tangem.domain.tangempay.model.*
import com.tangem.domain.wallets.derivations.DerivationsHelper
import com.tangem.hot.sdk.android.PassphraseValidator
import com.tangem.operations.ScanTask
import com.tangem.operations.derivation.DerivationTaskResponse
import com.tangem.operations.derivation.DeriveMultipleWalletPublicKeysTask
import com.tangem.operations.derivation.DeriveWalletPublicKeyTask
import com.tangem.operations.pins.SetUserCodeCommand
import com.tangem.operations.preflightread.PreflightReadFilter
import com.tangem.operations.usersetttings.SetUserCodeRecoveryAllowedTask
import com.tangem.operations.wallet.CreateWalletResponse
import com.tangem.sdk.api.CreateProductWalletTaskResponse
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.sdk.api.analytics.TangemSdkErrorEvent
import com.tangem.tap.common.analytics.paramsInterceptor.CardContextInterceptor
import com.tangem.sdk.api.analytics.CardSdkAnalyticsSession
import com.tangem.tap.domain.tasks.product.*
import com.tangem.tap.domain.tasks.tangempay.*
import com.tangem.tap.domain.twins.CreateFirstTwinWalletTask
import com.tangem.tap.domain.twins.CreateSecondTwinWalletTask
import com.tangem.tap.domain.twins.FinalizeTwinTask
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.Source
import com.tangem.tap.domain.walletregistration.ColdRegistrationCardContext
import com.tangem.tap.domain.walletregistration.ColdWalletRegistrationMode
import com.tangem.tap.domain.walletregistration.WalletRegistrationLauncher
import com.tangem.utils.logging.TangemLogger
import com.tangem.wallet.R
import dagger.Lazy
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import com.tangem.core.res.R as CoreResR

@Suppress("TooManyFunctions", "LargeClass", "LongParameterList")
internal class DefaultTangemSdkManager(
    private val cardSdkConfigRepository: CardSdkConfigRepository,
    private val resources: Resources,
    private val tangemPayChallengeTask: TangemPayGenerateAddressAndSignChallengeTask,
    private val tangemPayMoneyAccountTaskFactory: TangemPayGenerateMoneyAccountAddressTask.Factory,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val analyticsErrorHandler: AnalyticsErrorHandler,
    private val cardContextInterceptorFactory: CardContextInterceptor.Factory,
    private val cardRepository: CardRepository,
    private val derivationsHelper: DerivationsHelper,
    // Lazy breaks a DI cycle: the launcher -> hot wallet accessor -> LegacySettingsRepository ->
    // TangemSdkManager. It's only needed when a scan actually runs.
    private val walletRegistrationLauncher: Lazy<WalletRegistrationLauncher>,
    private val cardSdkAnalyticsSession: CardSdkAnalyticsSession,
) : TangemSdkManager {

    private val tangemSdk: TangemSdk
        get() = cardSdkConfigRepository.sdk

    private val userCodeRepository by lazy {
        AccessCodeRepository(
            keystoreManager = tangemSdk.keystoreManager,
            secureStorage = tangemSdk.secureStorage,
        )
    }

    private val cardAccessTokensRepository by lazy {
        CardAccessTokensRepository(
            keystoreManager = tangemSdk.keystoreManager,
            secureStorage = tangemSdk.secureStorage,
        )
    }

    override val isEnrollBiometricsNeeded: Boolean
        get() {
            val isNeedEnrollBiometrics = tangemSdk.authenticationManager.needEnrollBiometrics
            if (isNeedEnrollBiometrics) {
                analyticsErrorHandler.sendErrorEvent(
                    AnalyticsEvent(
                        category = "TangemSdkManager",
                        event = "needEnrollBiometrics",
                    ),
                )
            }
            return isNeedEnrollBiometrics
        }

    override val canUseBiometry: Boolean
        get() {
            val isCanUseBiometry = tangemSdk.authenticationManager.canAuthenticate || isEnrollBiometricsNeeded
            if (!isCanUseBiometry) {
                analyticsErrorHandler.sendErrorEvent(
                    AnalyticsEvent(
                        category = "TangemSdkManager",
                        event = "cantUseBiometry",
                    ),
                )
            }
            return isCanUseBiometry
        }

    override val keystoreManager: KeystoreManager
        get() = tangemSdk.keystoreManager

    override val secureStorage: SecureStorage
        get() = tangemSdk.secureStorage

    override val userCodeRequestPolicy: UserCodeRequestPolicy
        get() = tangemSdk.config.userCodeRequestPolicy

    override suspend fun checkNeedEnrollBiometrics(awaitInitialization: Boolean): Boolean {
        return isEnrollBiometricsNeeded
    }

    override suspend fun checkCanUseBiometry(awaitInitialization: Boolean): Boolean {
        return canUseBiometry
    }

    override suspend fun scanProduct(
        cardId: String?,
        messageRes: Int?,
        allowsRequestAccessCodeFromRepository: Boolean,
        shouldCheckIsAlreadyActivated: Boolean,
        source: AnalyticsParam.ScreensSources,
    ): CompletionResult<ScanResponse> {
        val message = Message(resources.getStringSafe(messageRes ?: CoreResR.string.initial_message_scan_header))
        return runTaskAsyncReturnOnMain(
            runnable = ScanProductTask(
                card = null,
                allowsRequestAccessCodeFromRepository = allowsRequestAccessCodeFromRepository,
                shouldCheckIsAlreadyActivated = shouldCheckIsAlreadyActivated,
                cardRepository = cardRepository,
            ),
            cardId = cardId,
            initialMessage = message,
            coldWalletRegistration = ColdWalletRegistrationMode.Enabled(Source.Scan),
            analyticsSource = source.asCardSdkEventsSource(),
        ).also { sendAnalytics(result = it, source = source) }
    }

    override suspend fun createProductWallet(
        scanResponse: ScanResponse,
        shouldReset: Boolean,
    ): CompletionResult<CreateProductWalletTaskResponse> {
        tangemSdk.config.setupForProduct(
            if (scanResponse.cardTypesResolver.isRing()) {
                ProductType.RING
            } else {
                ProductType.CARD
            },
        )

        return startSessionAsync(
            runnable = CreateProductWalletTask(
                cardTypesResolver = scanResponse.cardTypesResolver,
                shouldReset = shouldReset,
                derivationsHelper = derivationsHelper,
            ),
            preflightReadFilter = null,
            cardId = scanResponse.card.cardId,
            initialMessage = if (scanResponse.cardTypesResolver.isRing()) {
                Message(resources.getStringSafe(CoreResR.string.initial_message_create_wallet_body_ring))
            } else {
                Message(resources.getStringSafe(CoreResR.string.initial_message_create_wallet_body))
            },
            accessCode = null,
            iconScanRes = if (scanResponse.cardTypesResolver.isRing()) R.drawable.img_hand_scan_ring else null,
            coldWalletRegistration = ColdWalletRegistrationMode.Enabled(
                source = Source.CreateWallet,
                cardContext = ColdRegistrationCardContext.Known(scanResponse),
            ),
        )
            .doOnResult { tangemSdk.config.setupForProduct(ProductType.ANY) }
    }

    override suspend fun importWallet(
        scanResponse: ScanResponse,
        mnemonic: String,
        passphrase: String?,
        shouldReset: Boolean,
        shouldForceColdRegistration: Boolean,
    ): CompletionResult<CreateProductWalletTaskResponse> {
        // The card itself has no passphrase length limit, but a wallet the mobile wallet cannot reproduce
        // would break both the upgrade between them and importing the same seed phrase twice
        val passphraseError = runCatching {
            PassphraseValidator.validate(passphrase.orEmpty().toCharArray())
        }.exceptionOrNull()
        if (passphraseError != null) {
            return CompletionResult.Failure(TangemSdkError.ExceptionError(passphraseError))
        }

        val defaultMnemonic = try {
            DefaultMnemonic(mnemonic, tangemSdk.wordlist)
        } catch (e: TangemSdkError.MnemonicException) {
            return CompletionResult.Failure(e)
        }

        tangemSdk.config.setupForProduct(
            if (scanResponse.cardTypesResolver.isRing()) {
                ProductType.RING
            } else {
                ProductType.CARD
            },
        )

        return startSessionAsync(
            runnable = CreateProductWalletTask(
                cardTypesResolver = scanResponse.cardTypesResolver,
                derivationsHelper = derivationsHelper,
                mnemonic = defaultMnemonic,
                passphrase = passphrase,
                shouldReset = shouldReset,
            ),
            preflightReadFilter = null,
            cardId = scanResponse.card.cardId,
            initialMessage = if (scanResponse.cardTypesResolver.isRing()) {
                Message(resources.getStringSafe(CoreResR.string.initial_message_create_wallet_body_ring))
            } else {
                Message(resources.getStringSafe(CoreResR.string.initial_message_create_wallet_body))
            },
            accessCode = null,
            iconScanRes = null,
            // A forced registration rebinds the walletId a mobile wallet held before the upgrade
            coldWalletRegistration = if (shouldForceColdRegistration) {
                ColdWalletRegistrationMode.Enabled(
                    source = Source.Upgrade,
                    shouldForce = true,
                    cardContext = ColdRegistrationCardContext.Known(scanResponse),
                )
            } else {
                ColdWalletRegistrationMode.Enabled(
                    source = Source.ImportWallet,
                    cardContext = ColdRegistrationCardContext.Known(scanResponse),
                )
            },
        )
            .doOnResult { tangemSdk.config.setupForProduct(ProductType.ANY) }
    }

    private fun sendAnalytics(result: CompletionResult<ScanResponse>, source: AnalyticsParam.ScreensSources) {
        result
            .doOnSuccess { scanResponse ->
                // We don't use the standard analytics event enrichment mechanism with card context params here,
                // because we've just scanned a new card that may not yet be selected as the current one
                val analyticsEvent = Basic.CardWasScanned(source)
                val interceptor = cardContextInterceptorFactory.create(scanResponse)
                val params = analyticsEvent.params.toMutableMap()
                interceptor.intercept(params)

                analyticsEventHandler.send(event = analyticsEvent.withParams(params.toMap()))
            }
            .doOnFailure { tangemError ->
                TangemLogger.e("scanProduct failed: code=${tangemError.code}, message=${tangemError.customMessage}")
                (tangemError as? TangemSdkError)?.let { error ->
                    analyticsErrorHandler.sendErrorEvent(TangemSdkErrorEvent(error))
                }
            }
    }

    override suspend fun derivePublicKeys(
        cardId: String?,
        derivations: Map<ByteArrayKey, List<DerivationPath>>,
        preflightReadFilter: PreflightReadFilter?,
    ): CompletionResult<DerivationTaskResponse> {
        return runTaskAsyncReturnOnMain(
            runnable = DeriveMultipleWalletPublicKeysTask(derivations),
            cardId = cardId,
            preflightReadFilter = preflightReadFilter,
            coldWalletRegistration = ColdWalletRegistrationMode.Enabled(Source.Derivation),
        )
    }

    override suspend fun deriveExtendedPublicKey(
        cardId: String?,
        walletPublicKey: ByteArray,
        derivation: DerivationPath,
    ): CompletionResult<ExtendedPublicKey> = withContext(Dispatchers.Main) {
        runTaskAsyncReturnOnMain(
            runnable = DeriveWalletPublicKeyTask(walletPublicKey, derivation),
            cardId = cardId,
            coldWalletRegistration = ColdWalletRegistrationMode.Enabled(Source.Derivation),
        )
    }

    override suspend fun resetToFactorySettings(
        cardId: String,
        allowsRequestAccessCodeFromRepository: Boolean,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<Boolean> {
        return runTaskAsyncReturnOnMain(
            runnable = ResetToFactorySettingsTask(
                allowsRequestAccessCodeFromRepository = allowsRequestAccessCodeFromRepository,
            ),
            cardId = cardId,
            initialMessage = Message(resources.getStringSafe(CoreResR.string.card_settings_reset_card_to_factory)),
            // reset wipes the card — nothing to register
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
            analyticsSource = analyticsSource,
        )
    }

    override suspend fun resetBackupCard(
        cardNumber: Int,
        userWallet: UserWallet.Cold,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<Boolean> {
        return runTaskAsyncReturnOnMain(
            runnable = ResetBackupCardTask(userWallet),
            initialMessage = Message(
                resources.getStringSafe(
                    CoreResR.string.initial_message_reset_backup_card_header,
                    cardNumber.toString(),
                ),
            ),
            // reset wipes the card — nothing to register
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
            analyticsSource = analyticsSource,
        )
    }

    override suspend fun deleteSavedUserCodes(cardsIds: Set<String>): CompletionResult<Unit> {
        cardAccessTokensRepository.deleteTokens(cardsIds)
        return userCodeRepository.delete(cardsIds.toSet())
    }

    override suspend fun clearSavedUserCodes(): CompletionResult<Unit> {
        cardAccessTokensRepository.clear()
        return userCodeRepository.clear()
    }

    override suspend fun setPasscode(
        cardId: String?,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<SuccessResponse> {
        return runTaskAsyncReturnOnMain(
            runnable = SetUserCodeCommand.changePasscode(null),
            cardId = cardId,
            initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_change_passcode_body)),
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
            analyticsSource = analyticsSource,
        )
    }

    override suspend fun setAccessCode(
        cardId: String?,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<SuccessResponse> {
        return runTaskAsyncReturnOnMain(
            runnable = SetUserCodeCommand.changeAccessCode(null),
            cardId = cardId,
            initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_change_access_code_body)),
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
            analyticsSource = analyticsSource,
        )
    }

    override suspend fun setLongTap(
        cardId: String?,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<SuccessResponse> {
        return runTaskAsyncReturnOnMain(
            runnable = SetUserCodeCommand.resetUserCodes(),
            cardId = cardId,
            initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_tap_header)),
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
            analyticsSource = analyticsSource,
        )
    }

    override suspend fun setAccessCodeRecoveryEnabled(
        cardId: String?,
        enabled: Boolean,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<SuccessResponse> {
        return runTaskAsyncReturnOnMain(
            runnable = SetUserCodeRecoveryAllowedTask(enabled),
            cardId = cardId,
            initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_tap_header)),
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
            analyticsSource = analyticsSource,
        )
    }

    override suspend fun scanCard(
        cardId: String?,
        allowRequestAccessCodeFromRepository: Boolean,
    ): CompletionResult<CardDTO> {
        return runTaskAsyncReturnOnMain(
            runnable = ScanTask(allowRequestAccessCodeFromRepository),
            cardId = cardId,
            initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_tap_header)),
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
        )
            .map { CardDTO(it) }
    }

    override suspend fun <T> runTaskAsync(
        runnable: CardSessionRunnable<T>,
        preflightReadFilter: PreflightReadFilter?,
        cardId: String?,
        initialMessage: Message?,
        accessCode: String?,
        @DrawableRes iconScanRes: Int?,
        registerColdWallet: Boolean,
    ): CompletionResult<T> = startSessionAsync(
        runnable = runnable,
        preflightReadFilter = preflightReadFilter,
        cardId = cardId,
        initialMessage = initialMessage,
        accessCode = accessCode,
        iconScanRes = iconScanRes,
        // Of the callers outside this class only derive-and-sign registers the card
        coldWalletRegistration = if (registerColdWallet) {
            ColdWalletRegistrationMode.Enabled(Source.Sign)
        } else {
            ColdWalletRegistrationMode.Disabled
        },
    )

    @Suppress("LongParameterList")
    private suspend fun <T> startSessionAsync(
        runnable: CardSessionRunnable<T>,
        preflightReadFilter: PreflightReadFilter?,
        cardId: String?,
        initialMessage: Message?,
        accessCode: String?,
        @DrawableRes iconScanRes: Int?,
        coldWalletRegistration: ColdWalletRegistrationMode,
        analyticsSource: AnalyticsParam.ScreensSources? = null,
    ): CompletionResult<T> = coroutineScope {
        val actualRunnable = when (coldWalletRegistration) {
            is ColdWalletRegistrationMode.Enabled -> wrapWithColdRegistration(runnable, coldWalletRegistration)
            ColdWalletRegistrationMode.Disabled -> runnable
        }
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                tangemSdk.startSessionWithRunnable(
                    runnable = actualRunnable,
                    cardId = cardId,
                    initialMessage = initialMessage,
                    accessCode = accessCode,
                    preflightReadFilter = preflightReadFilter,
                    iconScanRes = iconScanRes,
                    callback = cardSdkAnalyticsSession.wrap(analyticsSource) { result ->
                        if (continuation.isActive) continuation.resume(result)
                    },
                )
            }
        }
    }

    private suspend fun <T> runTaskAsyncReturnOnMain(
        runnable: CardSessionRunnable<T>,
        cardId: String? = null,
        initialMessage: Message? = null,
        preflightReadFilter: PreflightReadFilter? = null,
        coldWalletRegistration: ColdWalletRegistrationMode,
        analyticsSource: AnalyticsParam.ScreensSources? = null,
    ): CompletionResult<T> {
        val result = startSessionAsync(
            runnable = runnable,
            preflightReadFilter = preflightReadFilter,
            cardId = cardId,
            initialMessage = initialMessage,
            accessCode = null,
            iconScanRes = null,
            coldWalletRegistration = coldWalletRegistration,
            analyticsSource = analyticsSource,
        )
        return withContext(Dispatchers.Main) { result }
    }

    /** The primary card's backup finalization is the only card session started outside this class that registers */
    override fun <T> withColdWalletRegistration(
        runnable: CardSessionRunnable<T>,
        shouldForceRegistration: Boolean,
    ): CardSessionRunnable<T> = wrapWithColdRegistration(
        runnable = runnable,
        // The backed-up wallet isn't selected yet: a new one is being onboarded, an upgraded one is still the mobile one
        registration = ColdWalletRegistrationMode.Enabled(
            source = Source.Backup,
            shouldForce = shouldForceRegistration,
            cardContext = ColdRegistrationCardContext.SessionCard,
        ),
    )

    /**
     * Wraps [runnable] so that the card is bound to the device via cold wallet registration on the
     * same NFC tap — after [runnable] succeeds, or mid-scan before the card attestation (see
     * [ColdWalletRegistrationHost]). Applied only when the call site enables the registration — currently scan /
     * wallet creation / key derivation; signing opts in separately in `TangemSigner`, and the primary
     * card's backup finalization goes through [withColdWalletRegistration]. Twin and walletless cards are skipped
     * inside [WalletRegistrationLauncher]. The registration is launched on the card session's own scope
     * (see [RegisterColdWalletRunnable]), so it can't outlive the tap.
     */
    private fun <T> wrapWithColdRegistration(
        runnable: CardSessionRunnable<T>,
        registration: ColdWalletRegistrationMode.Enabled,
    ): CardSessionRunnable<T> {
        return RegisterColdWalletRunnable(
            inner = runnable,
            launcher = walletRegistrationLauncher.get(),
            source = registration.source,
            shouldForceRegistration = registration.shouldForce,
            cardContext = registration.cardContext,
            outcome = registration.outcome,
        )
    }

    override fun changeDisplayedCardIdNumbersCount(scanResponse: ScanResponse?) {
        tangemSdk.config.cardIdDisplayFormat = when {
            scanResponse == null -> CardIdDisplayFormat.Full
            scanResponse.cardTypesResolver.isTangemTwins() -> TWIN_CARD_ID_DISPLAY_FORMAT
            else -> CardIdDisplayFormat.Full
        }
    }

    override fun setUserCodeRequestPolicy(policy: UserCodeRequestPolicy) {
        tangemSdk.config.userCodeRequestPolicy = policy
    }

    // region Twin-specific

    override suspend fun createFirstTwinWallet(cardId: String): CompletionResult<CreateWalletResponse> {
        val twinCardNumber = getTwinCardNumber(cardId)

        return withTwinCardIdDisplayFormat {
            runTaskAsync(
                runnable = CreateFirstTwinWalletTask(
                    firstCardId = cardId,
                    wrongTwinCardMessage = getWrongTwinCardMessage(twinCardNumber),
                ),
                preflightReadFilter = null,
                cardId = cardId,
                initialMessage = createTwinTapMessage(twinCardNumber),
                registerColdWallet = false,
            )
        }
    }

    override suspend fun createSecondTwinWallet(
        firstPublicKey: String,
        firstCardId: String,
        issuerKeys: KeyPair,
    ): CompletionResult<CreateWalletResponse> {
        val secondCardNumber = getTwinCardNumber(firstCardId).pairNumber()
        val task = CreateSecondTwinWalletTask(
            firstPublicKey = firstPublicKey,
            firstCardId = firstCardId,
            issuerKeys = issuerKeys,
            messages = CreateSecondTwinWalletTask.Messages(
                preparing = Message(resources.getStringSafe(CoreResR.string.twins_recreate_title_preparing)),
                creatingWallet = Message(resources.getStringSafe(CoreResR.string.twins_recreate_title_creating_wallet)),
                wrongTwinCard = getWrongTwinCardMessage(secondCardNumber),
                incompatibleTwinCard = resources.getStringSafe(CoreResR.string.twin_error_wrong_twin),
            ),
        )
        return withTwinCardIdDisplayFormat {
            runTaskAsync(
                runnable = task,
                preflightReadFilter = null,
                initialMessage = createTwinTapMessage(secondCardNumber),
                registerColdWallet = false,
            )
        }
    }

    /**
     * The format is global and follows the selected wallet, which may be another one in the middle of a Twin flow
     * (e.g. after the old Twin wallet is deleted on recreation).
     */
    private suspend fun <T> withTwinCardIdDisplayFormat(block: suspend () -> T): T {
        val previousFormat = tangemSdk.config.cardIdDisplayFormat
        tangemSdk.config.cardIdDisplayFormat = TWIN_CARD_ID_DISPLAY_FORMAT
        return try {
            block()
        } finally {
            tangemSdk.config.cardIdDisplayFormat = previousFormat
        }
    }

    override fun changeProductType(isRing: Boolean) {
        tangemSdk.config.setupForProduct(
            type = if (isRing) ProductType.RING else ProductType.CARD,
        )
    }

    override fun clearProductType() {
        tangemSdk.config.setupForProduct(type = ProductType.ANY)
    }

    override suspend fun finalizeTwin(
        secondCardPublicKey: ByteArray,
        issuerKeyPair: KeyPair,
        cardId: String,
    ): CompletionResult<ScanResponse> = withTwinCardIdDisplayFormat {
        runTaskAsync(
            runnable = FinalizeTwinTask(
                twinPublicKey = secondCardPublicKey,
                issuerKeys = issuerKeyPair,
                cardRepository = cardRepository,
            ),
            preflightReadFilter = null,
            cardId = cardId,
            initialMessage = createTwinTapMessage(getTwinCardNumber(cardId)),
            registerColdWallet = false,
        )
    }

    private fun getTwinCardNumber(cardId: String): TwinCardNumber {
        return requireNotNull(TwinsHelper.getTwinCardNumber(cardId)) { "Card is not a twin" }
    }

    private fun createTwinTapMessage(twinCardNumber: TwinCardNumber): Message {
        return Message(resources.getStringSafe(CoreResR.string.twins_recreate_title_format, twinCardNumber.number))
    }

    private fun getWrongTwinCardMessage(requiredTwinCardNumber: TwinCardNumber): String {
        return resources.getStringSafe(CoreResR.string.twin_error_same_card, requiredTwinCardNumber.number)
    }

    // endregion

    // region Tangem Pay

    override suspend fun tangemPayProduceInitialData(
        preflightReadFilter: PreflightReadFilter,
    ): Either<Throwable, TangemPayInitialData> {
        val result = runTaskAsyncReturnOnMain(
            runnable = tangemPayChallengeTask,
            cardId = null,
            initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_tap_header)),
            preflightReadFilter = preflightReadFilter,
            // Tangem Pay — not a cold wallet registration target
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
        )

        return when (result) {
            is CompletionResult.Failure<*> -> result.error.left()
            is CompletionResult.Success<TangemPayInitialData> -> result.data.right()
        }
    }

    override suspend fun deriveWalletKeysAndProduceTangemPayData(
        userWallet: UserWallet.Cold,
        derivations: Map<ByteArrayKey, List<DerivationPath>>,
        isTangemPayRequired: Boolean,
    ): Either<Throwable, WalletKeysAndTangemPayData> {
        val registration = CompletableDeferred<ColdWalletRegistrationOutcome>()
        val result = runTaskAsyncReturnOnMain(
            runnable = DeriveWalletKeysAndTangemPayTask(
                scanResponse = userWallet.scanResponse,
                derivations = derivations,
                tangemPayTask = tangemPayChallengeTask.takeIf { isTangemPayRequired },
            ),
            initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_tap_header)),
            preflightReadFilter = UserWalletIdPreflightReadFilter(userWallet),
            coldWalletRegistration = ColdWalletRegistrationMode.Enabled(Source.Derivation, outcome = registration),
        )

        return when (result) {
            is CompletionResult.Failure<*> -> result.error.left()
            is CompletionResult.Success<DeriveWalletKeysAndTangemPayTask.Result> -> WalletKeysAndTangemPayData(
                walletDerivedKeys = result.data.walletDerivedKeys,
                tangemPay = result.data.tangemPay,
                registration = registration.await(),
            ).right()
        }
    }

    override suspend fun tangemPayProduceMoneyAccountData(
        derivationPath: DerivationPath,
        preflightReadFilter: PreflightReadFilter,
    ): Either<Throwable, MoneyAccountActivationData> {
        val result = runTaskAsyncReturnOnMain(
            runnable = tangemPayMoneyAccountTaskFactory.create(moneyAccountDerivationPath = derivationPath),
            cardId = null,
            initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_tap_header)),
            preflightReadFilter = preflightReadFilter,
            // Tangem Pay — not a cold wallet registration target
            coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
        )

        return when (result) {
            is CompletionResult.Failure<*> -> result.error.left()
            is CompletionResult.Success<MoneyAccountActivationData> -> result.data.right()
        }
    }

    override suspend fun getWithdrawalSignature(
        hash: String,
        preflightReadFilter: PreflightReadFilter,
    ): Either<Throwable, WithdrawalSignatureResult> {
        return signTangemPayHash(
            hash = hash,
            derivationPath = TangemPayUtilities.customDerivationPath,
            preflightReadFilter = preflightReadFilter,
        )
    }

    override suspend fun signTangemPayHash(
        hash: String,
        derivationPath: DerivationPath,
        preflightReadFilter: PreflightReadFilter,
    ): Either<Throwable, WithdrawalSignatureResult> {
        return coroutineScope {
            val result = runTaskAsyncReturnOnMain(
                runnable = TangemPaySignHashTask(hash = hash.hexToBytes(), derivationPath = derivationPath),
                cardId = null,
                initialMessage = Message(resources.getStringSafe(CoreResR.string.initial_message_tap_header)),
                preflightReadFilter = preflightReadFilter,
                // Tangem Pay — not a cold wallet registration target
                coldWalletRegistration = ColdWalletRegistrationMode.Disabled,
            )

            return@coroutineScope when (result) {
                is CompletionResult.Failure<*> -> {
                    if (result.error is TangemSdkError.UserCancelled) {
                        WithdrawalSignatureResult.Cancelled.right()
                    } else {
                        result.error.left()
                    }
                }
                is CompletionResult.Success<String> -> {
                    WithdrawalSignatureResult.Success(result.data).right()
                }
            }
        }
    }

    // endregion

    private companion object {
        val TWIN_CARD_ID_DISPLAY_FORMAT = CardIdDisplayFormat.LastLuhn(numbers = 4)
    }
}

private fun AnalyticsParam.ScreensSources.asCardSdkEventsSource(): AnalyticsParam.ScreensSources? =
    takeIf { it == AnalyticsParam.ScreensSources.CardSettings }