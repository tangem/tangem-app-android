package com.tangem.domain.wallets.usecase

import arrow.core.Either
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.collectibles.account.derivation.CollectiblesOwnerKeysRepository
import com.tangem.domain.jointaccount.repository.JointOwnerKeysRepository
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.derivations.DerivationsRepository
import com.tangem.domain.wallets.derivations.HotMapDerivationsRepository
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.operations.derivation.ExtendedPublicKeysMap

/**
 * Finds, derives and stores [currencies]' missing network keys together with the wallet's missing joint-account
 * and collectibles owner keys, so a Cold wallet only needs one NFC tap.
 *
 * Reports what the card actually did as a [DerivationOutcome], so callers can tell a card that derived nothing
 * from one that derived at least a part of what was asked.
 */
class DeriveCurrencyAndOwnerKeysUseCase(
    private val derivationsRepository: DerivationsRepository,
    private val hotDerivationsRepository: HotMapDerivationsRepository,
    private val jointOwnerKeysRepository: JointOwnerKeysRepository,
    private val collectiblesOwnerKeysRepository: CollectiblesOwnerKeysRepository,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        currencies: List<CryptoCurrency>,
    ): Either<Throwable, DerivationOutcome> {
        return Either.catch {
            val derivations = findMissingDerivations(userWalletId, currencies)

            if (!derivations.hasPaths()) return@catch DerivationOutcome.NOTHING_MISSING

            val derivedKeys = derivationsRepository.derivePublicKeys(userWalletId, derivations)

            if (derivedKeys.derivedNothing()) DerivationOutcome.NOTHING_DERIVED else DerivationOutcome.DERIVED
        }
    }

    suspend operator fun invoke(
        userWallet: UserWallet.Hot,
        currencies: List<CryptoCurrency>,
        unlockHotWallet: UnlockHotWallet,
    ): Either<Throwable, DerivationOutcome> {
        return Either.catch {
            val derivations = findMissingDerivations(userWallet.walletId, currencies)

            if (!derivations.hasPaths()) return@catch DerivationOutcome.NOTHING_MISSING

            val derivedKeys = hotDerivationsRepository.derivePublicKeysWithUnlock(
                userWallet = userWallet,
                derivations = derivations,
                unlockHotWallet = unlockHotWallet,
            )
            derivationsRepository.storeDerivedKeys(userWallet.walletId, derivedKeys)

            if (derivedKeys.derivedNothing()) DerivationOutcome.NOTHING_DERIVED else DerivationOutcome.DERIVED
        }
    }

    suspend fun hasMissingKeys(
        userWalletId: UserWalletId,
        currencies: List<CryptoCurrency>,
    ): Either<Throwable, Boolean> {
        return Either.catch { findMissingDerivations(userWalletId, currencies).hasPaths() }
    }

    suspend fun findCurrenciesWithMissingKeys(
        userWalletId: UserWalletId,
        currencies: List<CryptoCurrency>,
    ): Either<Throwable, List<CryptoCurrency>> {
        return Either.catch {
            currencies.filter { currency ->
                derivationsRepository.findMissingDerivations(userWalletId, listOf(currency)).hasPaths()
            }
        }
    }

    suspend fun getMissingDerivations(
        userWalletId: UserWalletId,
        currencies: List<CryptoCurrency>,
    ): Either<Throwable, Map<ByteArrayKey, List<DerivationPath>>> {
        return Either.catch { findMissingDerivations(userWalletId, currencies) }
    }

    suspend fun storeDerivedKeys(
        userWalletId: UserWalletId,
        derivedKeys: Map<ByteArrayKey, ExtendedPublicKeysMap>,
    ): Either<Throwable, DerivationOutcome> {
        return Either.catch {
            derivationsRepository.storeDerivedKeys(userWalletId, derivedKeys)

            if (derivedKeys.derivedNothing()) DerivationOutcome.NOTHING_DERIVED else DerivationOutcome.DERIVED
        }
    }

    private suspend fun findMissingDerivations(
        userWalletId: UserWalletId,
        currencies: List<CryptoCurrency>,
    ): Map<ByteArrayKey, List<DerivationPath>> {
        val currencyDerivations = derivationsRepository.findMissingDerivations(userWalletId, currencies)
        val jointDerivations = jointOwnerKeysRepository.findMissingOwnerKeyDerivations(userWalletId)
        val collectiblesDerivation = collectiblesOwnerKeysRepository.findMissingOwnerKeyDerivation(userWalletId)

        return currencyDerivations.merge(jointDerivations).merge(collectiblesDerivation)
    }

    private fun Map<ByteArrayKey, List<DerivationPath>>.hasPaths(): Boolean {
        return values.any(List<DerivationPath>::isNotEmpty)
    }

    /**
     * A wallet that could not derive at all — a locked mobile wallet — answers with no entries, which is a
     * different case from one that answered for every requested seed key and derived not a single path.
     */
    private fun Map<ByteArrayKey, ExtendedPublicKeysMap>.derivedNothing(): Boolean {
        return isNotEmpty() && values.all(Map<*, *>::isEmpty)
    }

    private fun Map<ByteArrayKey, List<DerivationPath>>.merge(
        other: Map<ByteArrayKey, List<DerivationPath>>,
    ): Map<ByteArrayKey, List<DerivationPath>> {
        if (isEmpty()) return other
        if (other.isEmpty()) return this

        return (keys + other.keys).associateWith { key ->
            (this[key].orEmpty() + other[key].orEmpty()).distinct()
        }
    }
}