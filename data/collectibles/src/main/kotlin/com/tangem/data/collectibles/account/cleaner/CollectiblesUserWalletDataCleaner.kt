package com.tangem.data.collectibles.account.cleaner

import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.collectibles.activitylog.CollectiblesActivityLogRepository
import com.tangem.domain.collectibles.delegate.CollectiblesSessionKey
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

/**
 * Removes the recorded collectibles account and the session key of deleted wallets.
 *
 * [UserWalletId] is derived from the wallet key, so re-adding the same wallet reproduces the storage key: a
 * re-added wallet would open straight on the main screen and sign spins with a session key the vault may no longer
 * point at. The owner key needs no clearing — it lives in the wallet's derivations, which go with the wallet.
 *
 * @property accountRepository record of whether the wallet has a collectibles account
 * @property sessionKey        custodian of the vault's `session_key`
 * @property inventoryRepository keeper of the inventory's buyback offers
 * @property activityLogRepository keeper of the activity log's events
 */
internal class CollectiblesUserWalletDataCleaner @Inject constructor(
    private val accountRepository: CollectiblesAccountRepository,
    private val sessionKey: CollectiblesSessionKey,
    private val inventoryRepository: CollectiblesInventoryRepository,
    private val activityLogRepository: CollectiblesActivityLogRepository,
) : UserWalletDataCleaner {

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        userWalletIds.forEach { userWalletId ->
            // The session key goes first: its record is part of the account's entry, and clearing that entry would
            // leave the keystore key with nothing pointing at it.
            val accountId = AccountId.forCollectiblesAccount(userWalletId = userWalletId)

            runSuspendCatching { sessionKey.forget(accountId) }
                .onFailure { TangemLogger.e("Failed to clear the collectibles session key of $userWalletId", it) }

            runSuspendCatching { accountRepository.clearAccount(userWalletId) }
                .onFailure { TangemLogger.e("Failed to clear the collectibles account of $userWalletId", it) }
        }

        runSuspendCatching { inventoryRepository.clear(userWalletIds) }
            .onFailure { TangemLogger.e("Failed to clear the collectibles inventory of $userWalletIds", it) }

        runSuspendCatching { activityLogRepository.clear(userWalletIds) }
            .onFailure { TangemLogger.e("Failed to clear the collectibles activity log of $userWalletIds", it) }
    }
}