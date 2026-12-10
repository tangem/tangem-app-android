package com.tangem.features.onboarding.v2.addresssync.interactor

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.right
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.domain.tangempay.model.WalletKeysAndTangemPayData
import com.tangem.domain.tangempay.usecase.IsTangemPaySyncRequiredUseCase
import com.tangem.domain.tangempay.usecase.StoreTangemPayInitialDataUseCase
import com.tangem.domain.wallets.usecase.DerivationOutcome
import com.tangem.domain.wallets.usecase.DeriveCurrencyAndOwnerKeysUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

internal class SyncWalletOnDeviceInteractor @Inject constructor(
    private val deriveCurrencyAndOwnerKeysUseCase: DeriveCurrencyAndOwnerKeysUseCase,
    private val isTangemPaySyncRequiredUseCase: IsTangemPaySyncRequiredUseCase,
    private val storeTangemPayInitialDataUseCase: StoreTangemPayInitialDataUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val tangemSdkManager: TangemSdkManager,
) {

    private val tangemPaySyncRequirements = mutableMapOf<UserWalletId, Boolean>()

    suspend fun hasSomethingToSync(userWalletId: UserWalletId, currencies: List<CryptoCurrency>): Boolean {
        if (hasMissingKeys(userWalletId, currencies)) return true

        return findColdWallet(userWalletId) != null && isTangemPaySyncRequired(userWalletId)
    }

    suspend fun countMissingKeysByAccount(userWalletId: UserWalletId, accountList: AccountList?): List<Int> {
        return accountList?.accounts.orEmpty()
            .filterIsInstance<Account.Personal>()
            .map { account -> countCurrenciesWithMissingKeys(userWalletId, account.cryptoCurrencies) }
    }

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        currencies: List<CryptoCurrency>,
    ): Either<Throwable, WalletSyncOutcome> {
        val coldWallet = findColdWallet(userWalletId)

        return if (coldWallet != null) {
            syncColdWallet(coldWallet, currencies)
        } else {
            deriveCurrencyAndOwnerKeysUseCase(userWalletId, currencies)
                .map { outcome -> WalletSyncOutcome(derivation = outcome, registration = null) }
        }
    }

    private fun findColdWallet(userWalletId: UserWalletId): UserWallet.Cold? {
        return getUserWalletUseCase(userWalletId).getOrNull() as? UserWallet.Cold
    }

    private suspend fun hasMissingKeys(userWalletId: UserWalletId, currencies: List<CryptoCurrency>): Boolean {
        return deriveCurrencyAndOwnerKeysUseCase.hasMissingKeys(userWalletId, currencies).getOrElse { throwable ->
            TangemLogger.e("Unable to check the wallet's missing keys", throwable)
            true
        }
    }

    private suspend fun countCurrenciesWithMissingKeys(
        userWalletId: UserWalletId,
        currencies: List<CryptoCurrency>,
    ): Int {
        return deriveCurrencyAndOwnerKeysUseCase.findCurrenciesWithMissingKeys(userWalletId, currencies).fold(
            ifLeft = { throwable ->
                TangemLogger.e("Unable to count the currencies with missing keys", throwable)
                0
            },
            ifRight = List<CryptoCurrency>::size,
        )
    }

    private suspend fun isTangemPaySyncRequired(userWalletId: UserWalletId): Boolean {
        tangemPaySyncRequirements[userWalletId]?.let { return it }

        val isRequired = checkTangemPaySyncRequired(userWalletId) ?: return false
        tangemPaySyncRequirements[userWalletId] = isRequired

        return isRequired
    }

    private suspend fun checkTangemPaySyncRequired(userWalletId: UserWalletId): Boolean? {
        val result = withTimeoutOrNull(TANGEM_PAY_CHECK_TIMEOUT) { isTangemPaySyncRequiredUseCase(userWalletId) }
        if (result == null) TangemLogger.e("Tangem Pay sync check timed out")

        return result?.getOrElse { error ->
            TangemLogger.e("Unable to check whether Tangem Pay needs a sync: $error")
            null
        }
    }

    private suspend fun syncColdWallet(
        userWallet: UserWallet.Cold,
        currencies: List<CryptoCurrency>,
    ): Either<Throwable, WalletSyncOutcome> {
        val isTangemPayRequired = isTangemPaySyncRequired(userWallet.walletId)

        return deriveCurrencyAndOwnerKeysUseCase.getMissingDerivations(userWallet.walletId, currencies)
            .flatMap { derivations ->
                if (isTangemPayRequired || derivations.values.any(List<DerivationPath>::isNotEmpty)) {
                    tangemSdkManager.deriveWalletKeysAndProduceTangemPayData(
                        userWallet,
                        derivations,
                        isTangemPayRequired,
                    )
                        .flatMap { result -> store(userWallet.walletId, result, isTangemPayRequired) }
                } else {
                    WalletSyncOutcome(derivation = DerivationOutcome.NOTHING_MISSING, registration = null).right()
                }
            }
    }

    private suspend fun store(
        userWalletId: UserWalletId,
        result: WalletKeysAndTangemPayData,
        isTangemPayRequired: Boolean,
    ): Either<Throwable, WalletSyncOutcome> {
        val outcome = storeWalletKeys(userWalletId, result.walletDerivedKeys)
        val isTangemPayStored = result.tangemPay?.let { tangemPay -> storeTangemPay(userWalletId, tangemPay) } == true
        if (isTangemPayStored) tangemPaySyncRequirements[userWalletId] = false

        return outcome.map { keysOutcome ->
            WalletSyncOutcome(
                derivation = if (isTangemPayStored) DerivationOutcome.DERIVED else keysOutcome,
                registration = result.registration,
                isCardTapped = true,
                isTangemPaySynced = isTangemPayStored.takeIf { isTangemPayRequired },
            )
        }
    }

    private suspend fun storeWalletKeys(
        userWalletId: UserWalletId,
        derivedKeys: Map<ByteArrayKey, ExtendedPublicKeysMap>,
    ): Either<Throwable, DerivationOutcome> {
        if (derivedKeys.isEmpty()) return DerivationOutcome.NOTHING_MISSING.right()

        return deriveCurrencyAndOwnerKeysUseCase.storeDerivedKeys(userWalletId, derivedKeys)
    }

    private suspend fun storeTangemPay(
        userWalletId: UserWalletId,
        tangemPay: Either<Throwable, TangemPayInitialData>,
    ): Boolean {
        return tangemPay.fold(
            ifLeft = { throwable ->
                TangemLogger.e("Unable to produce Tangem Pay data", throwable)
                false
            },
            ifRight = { initialData ->
                storeTangemPayInitialDataUseCase(userWalletId, initialData)
                    .onLeft { TangemLogger.e("Unable to store Tangem Pay data", it) }
                    .isRight()
            },
        )
    }

    data class WalletSyncOutcome(
        val derivation: DerivationOutcome,
        val registration: ColdWalletRegistrationOutcome?,
        val isCardTapped: Boolean = false,
        val isTangemPaySynced: Boolean? = null,
    )

    private companion object {
        val TANGEM_PAY_CHECK_TIMEOUT = 5.seconds
    }
}