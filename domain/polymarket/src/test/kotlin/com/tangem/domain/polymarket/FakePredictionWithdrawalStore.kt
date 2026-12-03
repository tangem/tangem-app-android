package com.tangem.domain.polymarket

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import java.util.concurrent.ConcurrentHashMap

internal class FakePredictionWithdrawalStore : PredictionWithdrawalStore {

    private val records = ConcurrentHashMap<UserWalletId, PredictionWithdrawalRecord>()

    var readFailure: Throwable? = null

    override suspend fun save(userWalletId: UserWalletId, record: PredictionWithdrawalRecord) {
        records[userWalletId] = record
    }

    override suspend fun get(userWalletId: UserWalletId): PredictionWithdrawalRecord? {
        readFailure?.let { throw it }
        return records[userWalletId]
    }

    override suspend fun clear(userWalletId: UserWalletId) {
        records.remove(userWalletId)
    }

    override suspend fun clearBatch(userWalletId: UserWalletId, batch: PredictionWithdrawalBatch) {
        records.computeIfPresent(userWalletId) { _, record -> record.takeUnless { it.batch == batch } }
    }
}