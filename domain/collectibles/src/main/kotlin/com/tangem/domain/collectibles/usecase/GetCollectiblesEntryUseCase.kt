package com.tangem.domain.collectibles.usecase

import com.tangem.domain.collectibles.account.derivation.CollectiblesOwnerDeriver
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.wallet.isMultiCurrency
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Which wallet the collectibles open on, and whether on onboarding.
 *
 * A locked wallet is never offered, even when it holds an account: its accounts cannot be read until it is
 * unlocked. Neither is one that cannot hold the owner key ([CollectiblesOwnerDeriver.canDeriveOwner]).
 *
 * A wallet whose account waits for the address sync ([CollectiblesAccountStatusValue.MissedDerivation]) cannot be
 * entered, since the owner key is not on this device yet: it is never opened and does not count as a choice.
 */
private val BACKEND_DOCUMENT_TIMEOUT = 5.seconds
private val STATUS_LOADING_TIMEOUT = 2.seconds

class GetCollectiblesEntryUseCase @Inject constructor(
    private val userWalletsListRepository: UserWalletsListRepository,
    private val collectiblesAccountStatusSupplier: CollectiblesAccountStatusSupplier,
    private val collectiblesAccountRepository: CollectiblesAccountRepository,
    private val collectiblesOwnerDeriver: CollectiblesOwnerDeriver,
) {

    /** [preferredWalletId] is opened without a choice when it can be entered, and ignored otherwise. */
    suspend operator fun invoke(preferredWalletId: UserWalletId? = null): Entry {
        val statuses = coroutineScope {
            userWalletsListRepository.userWalletsSync()
                .filter(::isEligible)
                .map { wallet -> async { readStatus(wallet.walletId)?.let { status -> wallet.walletId to status } } }
                .awaitAll()
                .filterNotNull()
                .toMap()
        }

        val options = statuses
            .filterValues { it !is CollectiblesAccountStatusValue.MissedDerivation }
            .map { (walletId, status) ->
                Entry.Open(
                    userWalletId = walletId,
                    isOnboardingRequired = status is CollectiblesAccountStatusValue.NotOnboarded,
                )
            }

        return options.firstOrNull { it.userWalletId == preferredWalletId } ?: when {
            options.isEmpty() -> Entry.None
            options.size == 1 -> options.single()
            else -> Entry.ChooseWallet(options = options)
        }
    }

    /** Whether [userWallet] is considered at all; its account status then decides whether it can be entered. */
    fun isEligible(userWallet: UserWallet): Boolean = !userWallet.isLocked && userWallet.isMultiCurrency &&
        collectiblesOwnerDeriver.canDeriveOwner(userWallet)

    private suspend fun readStatus(userWalletId: UserWalletId): CollectiblesAccountStatusValue? {
        withTimeoutOrNull(BACKEND_DOCUMENT_TIMEOUT) {
            collectiblesAccountRepository.awaitAccountsDocument(userWalletId)
        }

        val statuses = collectiblesAccountStatusSupplier(userWalletId)

        return withTimeoutOrNull(STATUS_LOADING_TIMEOUT) {
            statuses.firstOrNull { it !is CollectiblesAccountStatusValue.Loading }
        } ?: statuses.firstOrNull()
    }

    sealed interface Entry {

        data object None : Entry

        data class Open(val userWalletId: UserWalletId, val isOnboardingRequired: Boolean) : Entry

        /** Each of [options] is what picking its wallet opens. */
        data class ChooseWallet(val options: List<Open>) : Entry {
            val enterable: Set<UserWalletId> get() = options.mapTo(hashSetOf(), Open::userWalletId)
        }
    }
}