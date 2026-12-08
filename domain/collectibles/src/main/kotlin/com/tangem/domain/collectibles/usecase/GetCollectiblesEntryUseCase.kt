package com.tangem.domain.collectibles.usecase

import com.tangem.domain.collectibles.account.derivation.CollectiblesOwnerDeriver
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.account.isAccountCreated
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.wallet.isMultiCurrency
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** Shared by both reads: without the document the status answers at once, so a separate status budget sits idle */
private val ENTRY_READ_TIMEOUT = 7.seconds

/**
 * Which wallet the collectibles open on, and whether on onboarding.
 *
 * A locked wallet is never offered, even when it holds an account: its accounts cannot be read until it is
 * unlocked. Neither is one that cannot hold the owner key ([CollectiblesOwnerDeriver.canDeriveOwner]).
 *
 * A wallet whose account waits for the address sync ([CollectiblesAccountStatusValue.MissedDerivation]) cannot be
 * entered, since the owner key is not on this device yet: it is never opened and does not count as a choice.
 */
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
        return withTimeoutOrNull(ENTRY_READ_TIMEOUT) {
            collectiblesAccountRepository.awaitAccountsDocument(userWalletId)
            entryStatus(userWalletId).firstOrNull { it !is CollectiblesAccountStatusValue.Loading }
        } ?: entryStatus(userWalletId).firstOrNull()
    }

    /** A recorded account decides the entry on its own: the status stays loading until its balance is priced */
    private fun entryStatus(userWalletId: UserWalletId): Flow<CollectiblesAccountStatusValue> {
        return combine(
            collectiblesAccountStatusSupplier(userWalletId),
            collectiblesAccountRepository.getStatus(userWalletId),
        ) { status, record ->
            record?.takeIf { status is CollectiblesAccountStatusValue.Loading && it.isAccountCreated } ?: status
        }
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