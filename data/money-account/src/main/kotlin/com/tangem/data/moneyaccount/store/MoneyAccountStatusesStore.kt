package com.tangem.data.moneyaccount.store

import androidx.datastore.core.DataStore
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.data.moneyaccount.converter.MoneyAccountStatusValueDMConverter
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.spend.datasource.tangempay.entity.MoneyAccountStatusValueDM
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

internal typealias MoneyAccountKeyWithStatus = Map<String, AccountStatus.Money>
internal typealias MoneyAccountKeyWithStatusDM = Map<String, MoneyAccountStatusValueDM>

internal class MoneyAccountStatusesStore(
    private val runtimeStore: RuntimeSharedStore<MoneyAccountKeyWithStatus>,
    private val persistenceDataStore: DataStore<MoneyAccountKeyWithStatusDM>,
    private val converter: MoneyAccountStatusValueDMConverter,
    private val userWalletsListRepository: UserWalletsListRepository,
    scope: AppCoroutineScope,
) {
    private val initialLoadJob: Job

    init {
        initialLoadJob = scope.launch {
            try {
                val cachedStatuses = persistenceDataStore.data.firstOrNull() ?: return@launch
                userWalletsListRepository.userWallets.filterNotNull().first()
                runtimeStore.store(value = restore(cachedStatuses))
            } catch (_: Exception) {
                runSuspendCatching { persistenceDataStore.updateData { emptyMap() } }
            }
        }
    }

    fun get(userWalletId: UserWalletId, currency: MoneyAccountCurrency): Flow<AccountStatus.Money?> {
        val key = createKey(userWalletId = userWalletId, currency = currency)
        return runtimeStore.get()
            .onStart { awaitInitialLoad() }
            .map { it[key] }
    }

    suspend fun getSyncOrNull(userWalletId: UserWalletId, currency: MoneyAccountCurrency): AccountStatus.Money? {
        awaitInitialLoad()
        return runtimeStore.getSyncOrNull()?.get(createKey(userWalletId = userWalletId, currency = currency))
    }

    suspend fun store(statuses: List<AccountStatus.Money>) {
        awaitInitialLoad()
        val keyWithStatus = statuses.associateBy { status ->
            createKey(userWalletId = status.account.userWalletId, currency = status.account.currency)
        }
        coroutineScope {
            launch { storeInRuntime(keyWithStatus = keyWithStatus) }
            launch { storeInPersistence(keyWithStatus = keyWithStatus) }
        }
    }

    suspend fun contains(userWalletId: UserWalletId, currency: MoneyAccountCurrency): Boolean {
        awaitInitialLoad()
        val key = createKey(userWalletId = userWalletId, currency = currency)
        return runtimeStore.getSyncOrDefault(emptyMap()).containsKey(key)
    }

    suspend fun clear(userWalletIds: List<UserWalletId>) {
        awaitInitialLoad()
        val keys = userWalletIds.flatMapTo(mutableSetOf()) { userWalletId ->
            MoneyAccountCurrency.entries.map { currency -> createKey(userWalletId = userWalletId, currency = currency) }
        }
        coroutineScope {
            launch { runtimeStore.update(default = emptyMap()) { it - keys } }
            launch { persistenceDataStore.updateData { it - keys } }
        }
    }

    private suspend fun storeInRuntime(keyWithStatus: MoneyAccountKeyWithStatus) {
        runtimeStore.update(default = emptyMap()) { stored -> stored + keyWithStatus }
    }

    private suspend fun storeInPersistence(keyWithStatus: MoneyAccountKeyWithStatus) {
        val keyWithStatusDM = buildMap {
            keyWithStatus.forEach { (key, status) ->
                converter.convert(value = status.value)?.let { statusDM -> put(key, statusDM) }
            }
        }
        if (keyWithStatusDM.isEmpty()) return
        persistenceDataStore.updateData { storedStatuses -> storedStatuses + keyWithStatusDM }
    }

    private suspend fun awaitInitialLoad() = initialLoadJob.join()

    private fun restore(cachedStatuses: MoneyAccountKeyWithStatusDM): MoneyAccountKeyWithStatus {
        return buildMap {
            cachedStatuses.forEach { (key, statusDM) ->
                val account = parseKey(key)
                runCatching {
                    converter.convertBack(
                        userWalletId = account.userWalletId,
                        currency = account.currency,
                        value = statusDM,
                    )
                }
                    .onSuccess { statusValue -> put(key, AccountStatus.Money(account, statusValue)) }
            }
        }
    }

    private fun createKey(userWalletId: UserWalletId, currency: MoneyAccountCurrency): String = when (currency) {
        MoneyAccountCurrency.USD -> userWalletId.stringValue
        MoneyAccountCurrency.EUR -> "$EUR_KEY_PREFIX${userWalletId.stringValue}"
    }

    private fun parseKey(key: String): Account.Money {
        val currency = if (key.startsWith(EUR_KEY_PREFIX)) MoneyAccountCurrency.EUR else MoneyAccountCurrency.USD
        val rawUserWalletId = key.removePrefix(EUR_KEY_PREFIX)
        return Account.Money(userWalletId = UserWalletId(rawUserWalletId), currency = currency)
    }

    private companion object {
        const val EUR_KEY_PREFIX = "eur_"
    }
}