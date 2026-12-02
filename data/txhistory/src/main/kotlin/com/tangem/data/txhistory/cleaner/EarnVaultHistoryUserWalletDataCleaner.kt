package com.tangem.data.txhistory.cleaner

import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.store.datasource.txhistory.db.dao.EarnVaultTransactionDao
import com.tangem.store.datasource.txhistory.db.dao.HistorySyncStateDao
import com.tangem.store.datasource.txhistory.db.entity.sync.HistorySyncStateEntity
import javax.inject.Inject

internal class EarnVaultHistoryUserWalletDataCleaner @Inject constructor(
    private val dao: EarnVaultTransactionDao,
    private val historySyncStateDao: HistorySyncStateDao,
) : UserWalletDataCleaner {

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        val ids = userWalletIds.map(UserWalletId::stringValue)
        dao.delete(ids)
        historySyncStateDao.deleteByTypePrefix(
            typePrefix = HistorySyncStateEntity.EARN_VAULT_TYPE_PREFIX,
            userWalletIds = ids,
        )
    }
}