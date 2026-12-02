package com.tangem.data.tangempay.store

import com.tangem.data.tangempay.entity.BankWithdrawAttemptDM
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.setJson
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.tangempay.repository.BankWithdrawAttemptStore
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

internal class DefaultBankWithdrawAttemptStore(
    private val prefs: AppPreferencesStore,
    private val spendPreferencesKeys: SpendPreferencesKeys,
    private val json: Json,
) : BankWithdrawAttemptStore {

    private val serializer = ListSerializer(BankWithdrawAttemptDM.serializer())

    override suspend fun getAll(userWalletId: UserWalletId): List<BankWithdrawAttempt> {
        val key = spendPreferencesKeys.moneyAccountWithdrawAttempts(userWalletId)
        return decode(prefs.data.first()[key]).map { it.toDomainModel() }
    }

    override suspend fun save(userWalletId: UserWalletId, attempt: BankWithdrawAttempt) {
        val record = attempt.toDataModel()
        edit(userWalletId) { current -> current.filterNot { it.id == record.id } + record }
    }

    override suspend fun remove(userWalletId: UserWalletId, attemptIds: Set<String>) {
        edit(userWalletId) { current -> current.filterNot { it.id in attemptIds } }
    }

    override suspend fun clear(userWalletId: UserWalletId) {
        val key = spendPreferencesKeys.moneyAccountWithdrawAttempts(userWalletId)
        prefs.editData { preferences -> preferences.remove(key) }
    }

    private suspend fun edit(
        userWalletId: UserWalletId,
        transform: (List<BankWithdrawAttemptDM>) -> List<BankWithdrawAttemptDM>,
    ) {
        val key = spendPreferencesKeys.moneyAccountWithdrawAttempts(userWalletId)
        prefs.editData { preferences ->
            val current = decode(preferences[key])
            preferences.setJson(key = key, json = json, serializer = serializer, value = transform(current))
        }
    }

    private fun decode(encoded: String?): List<BankWithdrawAttemptDM> =
        encoded?.let { json.decodeFromString(serializer, it) }.orEmpty()

    private fun BankWithdrawAttempt.toDataModel() = BankWithdrawAttemptDM(
        id = id,
        productInstanceId = productInstanceId,
        idempotencyKey = idempotencyKey,
        rail = rail?.name,
        bankAccountId = bankAccountId,
        isRecipientSaved = isRecipientSaved,
        depositAddress = depositAddress,
        amount = amount.toPlainString(),
        fee = fee.toPlainString(),
        accountAddress = accountAddress,
        executorNonce = executorNonce.toString(),
        eip712Hash = eip712Hash,
        signedAtMillis = signedAtMillis,
        txHash = txHash,
        competingTxHashes = competingTxHashes,
        isOutcomeReported = isOutcomeReported,
    )

    private fun BankWithdrawAttemptDM.toDomainModel() = BankWithdrawAttempt(
        id = id,
        productInstanceId = productInstanceId,
        idempotencyKey = idempotencyKey,
        rail = BankRail.entries.firstOrNull { it.name == rail },
        bankAccountId = bankAccountId,
        isRecipientSaved = isRecipientSaved,
        depositAddress = depositAddress,
        amount = amount.toBigDecimal(),
        fee = fee.toBigDecimal(),
        accountAddress = accountAddress,
        executorNonce = executorNonce.toBigInteger(),
        eip712Hash = eip712Hash,
        signedAtMillis = signedAtMillis,
        txHash = txHash,
        competingTxHashes = competingTxHashes,
        isOutcomeReported = isOutcomeReported,
    )
}