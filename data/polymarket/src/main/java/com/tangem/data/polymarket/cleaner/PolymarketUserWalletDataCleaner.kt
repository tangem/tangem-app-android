package com.tangem.data.polymarket.cleaner

import com.tangem.data.polymarket.store.PredictionAccountStatusStore
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketCredentialsStore
import com.tangem.domain.polymarket.PolymarketHeldPositionsStore
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.PredictionDepositRequisitesStore
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBannerStore
import com.tangem.domain.polymarket.sessionkey.PolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

/**
 * Removes the Polymarket CLOB credentials, the cached prediction account status and positions value, the
 * onboarding confirmation record, the funding requisites, the in-flight withdrawal record, the session key and its
 * readiness and refusals, and the fast trading banner dismissals of deleted wallets.
 *
 * [UserWalletId] is derived from the wallet key, so re-adding the same wallet reproduces the storage key.
 * Without this, the credentials of a deleted wallet are handed back to it: the onboarding run returns any
 * stored entry before asking for a signature, so the card tap that proves key custody never happens — and
 * the entry would otherwise survive for the life of the install, unreachable by any later cleanup. The cached
 * status is cleared for the same reason: a re-added wallet would otherwise show the balance of the wallet the
 * user deleted until the first refresh lands.
 *
 * @property credentialsStore             secure storage of the L2 API credentials
 * @property predictionAccountStatusStore cache of the prediction account status
 * @property onboardedStore               record of wallets the backend confirmed as ready to trade
 * @property requisitesStore              session store of the funding requisites
 * @property withdrawalStore              record of the withdrawal batch still awaiting the relayer
 * @property sessionKeyStore              session keys held on this device
 * @property sessionKeyTradingStore       readiness and refusals of those session keys
 */
@Suppress("LongParameterList")
internal class PolymarketUserWalletDataCleaner @Inject constructor(
    private val credentialsStore: PolymarketCredentialsStore,
    private val predictionAccountStatusStore: PredictionAccountStatusStore,
    private val onboardedStore: PolymarketOnboardedStore,
    private val requisitesStore: PredictionDepositRequisitesStore,
    private val withdrawalStore: PredictionWithdrawalStore,
    private val sessionKeyStore: PolymarketSessionKeyStore,
    private val sessionKeyTradingStore: PolymarketSessionKeyTradingStore,
    private val fastTradingBannerStore: PolymarketFastTradingBannerStore,
    private val pendingAuthorizationStore: PolymarketPendingAuthorizationStore,
    private val heldPositionsStore: PolymarketHeldPositionsStore,
) : UserWalletDataCleaner {

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        userWalletIds.forEach { userWalletId ->
            runSuspendCatching { credentialsStore.clear(userWalletId) }
                .onFailure { TangemLogger.e("Failed to clear the credentials of $userWalletId", it) }

            runSuspendCatching { predictionAccountStatusStore.clear(userWalletId) }
                .onFailure { TangemLogger.e("Failed to clear the account status of $userWalletId", it) }

            runSuspendCatching { onboardedStore.clear(userWalletId) }
                .onFailure { TangemLogger.e("Failed to clear the onboarded flag of $userWalletId", it) }

            runSuspendCatching { requisitesStore.clear(userWalletId) }
                .onFailure { TangemLogger.e("Failed to clear the funding requisites of $userWalletId", it) }

            runSuspendCatching { withdrawalStore.clear(userWalletId) }
                .onFailure { TangemLogger.e("Failed to clear the withdrawal record of $userWalletId", it) }

            sessionKeyTradingStore.clear(userWalletId)

            sessionKeyStore.delete(userWalletId)
                .onLeft { TangemLogger.e("Failed to delete the session key of $userWalletId: $it") }

            fastTradingBannerStore.clear(userWalletId)

            pendingAuthorizationStore.clear(userWalletId)

            heldPositionsStore.clear(userWalletId)
        }
    }
}