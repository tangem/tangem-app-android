package com.tangem.tap.domain.sdk.impl

import androidx.annotation.DrawableRes
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.Message
import com.tangem.common.CompletionResult
import com.tangem.common.KeyPair
import com.tangem.common.SuccessResponse
import com.tangem.common.authentication.keystore.DummyKeystoreManager
import com.tangem.common.core.CardSessionRunnable
import com.tangem.common.core.TangemSdkError
import com.tangem.common.core.UserCodeRequestPolicy
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.common.services.InMemoryStorage
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.crypto.hdWallet.bip32.ExtendedPublicKey
import com.tangem.domain.jointaccount.model.JointAccountSignResult
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tangempay.WithdrawalSignatureResult
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.domain.tangempay.model.MoneyAccountActivationData
import com.tangem.domain.tangempay.model.WalletKeysAndTangemPayData
import com.tangem.lib.auth.session.DeviceRegistrar
import com.tangem.lib.auth.session.WalletRegistrar
import com.tangem.operations.derivation.DerivationTaskResponse
import com.tangem.operations.preflightread.PreflightReadFilter
import com.tangem.operations.wallet.CreateWalletResponse
import com.tangem.sdk.api.CreateProductWalletTaskResponse
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.tap.domain.sdk.mocks.MockColdWalletRegistration
import com.tangem.tap.domain.sdk.mocks.MockProvider
import com.tangem.tap.domain.sdk.mocks.showMockCardPicker
import com.tangem.tap.domain.tasks.jointaccount.JointAccountSignTask
import dagger.Lazy

@Suppress("TooManyFunctions")
class MockTangemSdkManager(
    private val foregroundActivityProvider: ForegroundActivityProvider,
    deviceRegistrar: Lazy<DeviceRegistrar>,
    walletRegistrar: Lazy<WalletRegistrar>,
) : TangemSdkManager {

    private val coldWalletRegistration = MockColdWalletRegistration(deviceRegistrar, walletRegistrar)

    private var userCodeRequestPolicyInternal: UserCodeRequestPolicy = UserCodeRequestPolicy.Default

    override val canUseBiometry: Boolean = false

    override val isEnrollBiometricsNeeded: Boolean = false

    override val keystoreManager = DummyKeystoreManager()

    override val secureStorage = InMemoryStorage()

    override val userCodeRequestPolicy: UserCodeRequestPolicy
        get() = userCodeRequestPolicyInternal

    override suspend fun checkCanUseBiometry(awaitInitialization: Boolean): Boolean = canUseBiometry

    override suspend fun checkNeedEnrollBiometrics(awaitInitialization: Boolean): Boolean = isEnrollBiometricsNeeded

    override suspend fun scanProduct(
        cardId: String?,
        messageRes: Int?,
        allowsRequestAccessCodeFromRepository: Boolean,
        shouldCheckIsAlreadyActivated: Boolean,
        source: AnalyticsParam.ScreensSources,
    ): CompletionResult<ScanResponse> {
        if (!MockProvider.isPreset) {
            val activity = foregroundActivityProvider.foregroundActivity
            if (activity != null) {
                val selectedMock = showMockCardPicker(activity)
                if (selectedMock != null) {
                    MockProvider.setMocksWithoutPresetFlag(selectedMock)
                } else {
                    return CompletionResult.Failure(TangemSdkError.UserCancelled())
                }
            }
        }
        val result = MockProvider.getScanResponse()
        if (result is CompletionResult.Success) {
            coldWalletRegistration.register(result.data.card)
        }
        return result
    }

    override suspend fun createProductWallet(
        scanResponse: ScanResponse,
        shouldReset: Boolean,
    ): CompletionResult<CreateProductWalletTaskResponse> {
        return MockProvider.getCreateProductWalletResponse().registerColdWallet()
    }

    override suspend fun importWallet(
        scanResponse: ScanResponse,
        mnemonic: String,
        passphrase: String?,
        shouldReset: Boolean,
        shouldForceColdRegistration: Boolean,
    ): CompletionResult<CreateProductWalletTaskResponse> {
        return MockProvider.getImportWalletResponse().registerColdWallet()
    }

    private suspend fun CompletionResult<CreateProductWalletTaskResponse>.registerColdWallet() = also { result ->
        if (result is CompletionResult.Success) coldWalletRegistration.register(result.data.card)
    }

    override suspend fun derivePublicKeys(
        cardId: String?,
        derivations: Map<ByteArrayKey, List<DerivationPath>>,
        preflightReadFilter: PreflightReadFilter?,
    ): CompletionResult<DerivationTaskResponse> {
        return MockProvider.getDerivationTaskResponse()
    }

    override suspend fun deriveExtendedPublicKey(
        cardId: String?,
        walletPublicKey: ByteArray,
        derivation: DerivationPath,
    ): CompletionResult<ExtendedPublicKey> {
        return MockProvider.getExtendedPublicKey()
    }

    override suspend fun resetToFactorySettings(
        cardId: String,
        allowsRequestAccessCodeFromRepository: Boolean,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<Boolean> {
        return CompletionResult.Success(true)
    }

    override suspend fun resetBackupCard(
        cardNumber: Int,
        userWallet: UserWallet.Cold,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<Boolean> {
        return CompletionResult.Success(true)
    }

    override suspend fun deleteSavedUserCodes(cardsIds: Set<String>): CompletionResult<Unit> {
        return CompletionResult.Success(Unit)
    }

    override suspend fun clearSavedUserCodes(): CompletionResult<Unit> {
        return CompletionResult.Success(Unit)
    }

    override suspend fun setPasscode(
        cardId: String?,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<SuccessResponse> {
        return MockProvider.getSuccessResponse()
    }

    override suspend fun setAccessCode(
        cardId: String?,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<SuccessResponse> {
        return MockProvider.getSuccessResponse()
    }

    override suspend fun setLongTap(
        cardId: String?,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<SuccessResponse> {
        return MockProvider.getSuccessResponse()
    }

    override suspend fun setAccessCodeRecoveryEnabled(
        cardId: String?,
        enabled: Boolean,
        analyticsSource: AnalyticsParam.ScreensSources?,
    ): CompletionResult<SuccessResponse> {
        return MockProvider.getSuccessResponse()
    }

    override suspend fun scanCard(
        cardId: String?,
        allowRequestAccessCodeFromRepository: Boolean,
    ): CompletionResult<CardDTO> {
        return MockProvider.getCardDto()
    }

    override suspend fun <T> runTaskAsync(
        runnable: CardSessionRunnable<T>,
        preflightReadFilter: PreflightReadFilter?,
        cardId: String?,
        initialMessage: Message?,
        accessCode: String?,
        @DrawableRes iconScanRes: Int?,
        registerColdWallet: Boolean,
    ): CompletionResult<T> = when (runnable) {
        // The cold-wallet joint account signer runs this NFC task; there is no card in tests, so return a
        // canned result — the backend mock accepts any signature, and the owner key is not persisted.
        is JointAccountSignTask -> {
            @Suppress("UNCHECKED_CAST")
            CompletionResult.Success(mockJointAccountSignResult() as T)
        }
        else -> error("This method is deprecated")
    }

    private fun mockJointAccountSignResult(): JointAccountSignResult = JointAccountSignResult(
        ownerAddress = "0x6095a44f1336c715F5E52F427d6cc79dA5aB5603",
        canonicalPayload = ByteArray(size = 0),
        signature = "0x" + "12".repeat(n = 64) + "1b",
        derivedKeys = emptyMap(),
    )

    override fun <T> withColdWalletRegistration(
        runnable: CardSessionRunnable<T>,
        shouldForceRegistration: Boolean,
    ): CardSessionRunnable<T> = runnable

    override fun changeDisplayedCardIdNumbersCount(scanResponse: ScanResponse?) {
        // intentionally do nothing
    }

    override fun setUserCodeRequestPolicy(policy: UserCodeRequestPolicy) {
        userCodeRequestPolicyInternal = policy
    }

    // region Twin-specific

    override suspend fun createFirstTwinWallet(cardId: String): CompletionResult<CreateWalletResponse> {
        return MockProvider.createFirstTwinWallet()
    }

    override suspend fun createSecondTwinWallet(
        firstPublicKey: String,
        firstCardId: String,
        issuerKeys: KeyPair,
    ): CompletionResult<CreateWalletResponse> {
        return MockProvider.createSecondTwinWallet()
    }

    override fun changeProductType(isRing: Boolean) = Unit

    override fun clearProductType() = Unit

    override suspend fun finalizeTwin(
        secondCardPublicKey: ByteArray,
        issuerKeyPair: KeyPair,
        cardId: String,
    ): CompletionResult<ScanResponse> {
        return MockProvider.finalizeTwin()
    }

    // endregion

    // region Tangem Pay

    override suspend fun tangemPayProduceInitialData(
        preflightReadFilter: PreflightReadFilter,
    ): Either<Throwable, TangemPayInitialData> {
        error("Not implemented")
    }

    override suspend fun deriveWalletKeysAndProduceTangemPayData(
        userWallet: UserWallet.Cold,
        derivations: Map<ByteArrayKey, List<DerivationPath>>,
        isTangemPayRequired: Boolean,
    ): Either<Throwable, WalletKeysAndTangemPayData> {
        return when (val result = MockProvider.getDerivationTaskResponse()) {
            is CompletionResult.Failure -> result.error.left()
            is CompletionResult.Success -> WalletKeysAndTangemPayData(
                walletDerivedKeys = result.data.entries,
                tangemPay = if (isTangemPayRequired) NotImplementedError().left() else null,
                registration = ColdWalletRegistrationOutcome.Registered,
            ).right()
        }
    }

    override suspend fun tangemPayProduceMoneyAccountData(
        derivationPath: DerivationPath,
        preflightReadFilter: PreflightReadFilter,
    ): Either<Throwable, MoneyAccountActivationData> {
        error("Not implemented")
    }

    override suspend fun getWithdrawalSignature(
        hash: String,
        preflightReadFilter: PreflightReadFilter,
    ): Either<Throwable, WithdrawalSignatureResult> {
        return WithdrawalSignatureResult.Success(signature = "12".repeat(n = 64) + "1b").right()
    }

    override suspend fun signTangemPayHash(
        hash: String,
        derivationPath: DerivationPath,
        preflightReadFilter: PreflightReadFilter,
    ): Either<Throwable, WithdrawalSignatureResult> {
        return WithdrawalSignatureResult.Success(signature = "12".repeat(n = 64) + "1b").right()
    }

    // endregion
}