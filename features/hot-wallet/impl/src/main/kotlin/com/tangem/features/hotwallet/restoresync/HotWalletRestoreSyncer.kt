package com.tangem.features.hotwallet.restoresync

import arrow.core.getOrElse
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.usecase.IsTangemPaySyncRequiredUseCase
import com.tangem.domain.tangempay.usecase.ProduceTangemPayHotInitialDataUseCase
import com.tangem.domain.tokens.MultiWalletAccountListFetcher
import com.tangem.domain.tokens.wallet.WalletBalanceFetcher
import com.tangem.domain.wallets.hot.RestoredWalletSyncStatus
import com.tangem.domain.wallets.models.WalletSyncResult
import com.tangem.domain.wallets.usecase.ClearHotWalletContextualUnlockUseCase
import com.tangem.domain.wallets.usecase.DeriveCurrencyAndOwnerKeysUseCase
import com.tangem.domain.wallets.usecase.GetHotWalletContextualUnlockUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.SyncWalletWithRemoteUseCase
import com.tangem.domain.wallets.usecase.UnlockHotWalletContextualUseCase
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.sdk.api.experiments.SimpleRestoreExperiments
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Suppress("LongParameterList")
@Singleton
internal class HotWalletRestoreSyncer @Inject constructor(
    private val appCoroutineScope: AppCoroutineScope,
    private val syncWalletWithRemoteUseCase: SyncWalletWithRemoteUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val unlockHotWalletContextualUseCase: UnlockHotWalletContextualUseCase,
    private val getHotWalletContextualUnlockUseCase: GetHotWalletContextualUnlockUseCase,
    private val clearHotWalletContextualUnlockUseCase: ClearHotWalletContextualUnlockUseCase,
    private val multiWalletAccountListFetcher: MultiWalletAccountListFetcher,
    private val singleAccountListSupplier: SingleAccountListSupplier,
    private val deriveCurrencyAndOwnerKeysUseCase: DeriveCurrencyAndOwnerKeysUseCase,
    private val isTangemPaySyncRequiredUseCase: IsTangemPaySyncRequiredUseCase,
    private val produceTangemPayHotInitialDataUseCase: ProduceTangemPayHotInitialDataUseCase,
    private val walletBalanceFetcher: WalletBalanceFetcher,
    private val simpleRestoreExperiments: SimpleRestoreExperiments,
) : RestoredWalletSyncStatus {

    private val pendingRemoteSyncs = ConcurrentHashMap<UserWalletId, Deferred<WalletSyncResult>>()
    private val syncingWalletIds = MutableStateFlow(emptySet<UserWalletId>())

    override fun isSyncing(userWalletId: UserWalletId): Flow<Boolean> {
        return syncingWalletIds.map { userWalletId in it }.distinctUntilChanged()
    }

    fun syncWithRemote(userWalletId: UserWalletId): Deferred<WalletSyncResult> {
        val remoteSync = appCoroutineScope.async(start = CoroutineStart.LAZY) {
            syncWalletWithRemoteUseCase(userWalletId).also { result ->
                if (result == WalletSyncResult.Created) pendingRemoteSyncs.remove(userWalletId)
            }
        }

        pendingRemoteSyncs[userWalletId] = remoteSync
        remoteSync.start()

        return remoteSync
    }

    fun onAuthSettled(userWalletId: UserWalletId, accessCode: CharArray?) {
        val remoteSync = pendingRemoteSyncs.remove(userWalletId)
        if (remoteSync == null || !simpleRestoreExperiments.isActivatedWalletSyncEnabled) {
            accessCode?.wipe()
            return
        }

        syncingWalletIds.update { it + userWalletId }
        appCoroutineScope.launch {
            try {
                sync(userWalletId, remoteSync, accessCode)
            } finally {
                syncingWalletIds.update { it - userWalletId }
            }
        }
    }

    private suspend fun sync(
        userWalletId: UserWalletId,
        remoteSync: Deferred<WalletSyncResult>,
        accessCode: CharArray?,
    ) {
        val hotWallet = getUserWalletUseCase(userWalletId).getOrNull() as? UserWallet.Hot
        if (hotWallet == null) {
            accessCode?.wipe()
            TangemLogger.e("Restored wallet sync skipped: no hot wallet found")
            return
        }

        val unlock = openContext(hotWallet, accessCode) ?: return

        val isRestored = try {
            val isRestored = remoteSync.await() == WalletSyncResult.AlreadyExists
            if (isRestored) syncKeysAndTangemPay(hotWallet, unlock.unlockHotWallet)
            isRestored
        } finally {
            release(unlock)
        }

        if (isRestored) {
            walletBalanceFetcher(WalletBalanceFetcher.Params(userWalletId = userWalletId))
                .onLeft { TangemLogger.e("Unable to fetch the restored wallet balance", it) }
        }
    }

    private suspend fun openContext(hotWallet: UserWallet.Hot, accessCode: CharArray?): SyncUnlock? {
        try {
            val existing = getHotWalletContextualUnlockUseCase(hotWallet.hotWalletId).getOrNull()
            if (existing != null) return SyncUnlock(unlockHotWallet = existing, isOwned = false)

            val auth = if (accessCode != null) HotAuth.Password(accessCode) else HotAuth.NoAuth

            return unlockHotWalletContextualUseCase(hotWallet.hotWalletId, auth)
                .map { SyncUnlock(unlockHotWallet = it, isOwned = true) }
                .getOrElse { error ->
                    TangemLogger.e("Unable to unlock the restored wallet for sync", error)
                    null
                }
        } finally {
            accessCode?.wipe()
        }
    }

    private suspend fun syncKeysAndTangemPay(hotWallet: UserWallet.Hot, unlockHotWallet: UnlockHotWallet) {
        val userWalletId = hotWallet.walletId

        multiWalletAccountListFetcher(MultiWalletAccountListFetcher.Params(userWalletId = userWalletId))
            .getOrElse { error ->
                TangemLogger.e("Unable to fetch the restored wallet accounts", error)
                return
            }

        val currencies = singleAccountListSupplier.getSyncOrNull(userWalletId)?.flattenCurrencies().orEmpty()

        deriveCurrencyAndOwnerKeysUseCase(hotWallet, currencies, unlockHotWallet)
            .onLeft { TangemLogger.e("Unable to derive the restored wallet keys", it) }

        if (isTangemPaySyncRequired(userWalletId)) {
            produceTangemPayHotInitialDataUseCase(hotWallet, unlockHotWallet)
                .onLeft { TangemLogger.e("Unable to sync Tangem Pay of the restored wallet", it) }
        }
    }

    private suspend fun isTangemPaySyncRequired(userWalletId: UserWalletId): Boolean {
        return isTangemPaySyncRequiredUseCase(userWalletId).getOrElse { error ->
            TangemLogger.e("Unable to check whether Tangem Pay needs a sync: $error")
            false
        }
    }

    private fun release(unlock: SyncUnlock) {
        if (!unlock.isOwned) return

        val hotWalletId = unlock.unlockHotWallet.walletId
        if (getHotWalletContextualUnlockUseCase(hotWalletId).getOrNull() === unlock.unlockHotWallet) {
            clearHotWalletContextualUnlockUseCase(hotWalletId)
        }
    }

    private fun CharArray.wipe() {
        fill(Char.MIN_VALUE)
    }

    private class SyncUnlock(val unlockHotWallet: UnlockHotWallet, val isOwned: Boolean)
}