package com.tangem.data.txhistory.csv

import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

/** A deleted wallet takes its export with it: the loading stops and what it loaded and wrote is removed */
internal class CsvHistoryUserWalletDataCleaner @Inject constructor(
    private val loadManager: DefaultCsvHistoryLoadManager,
) : UserWalletDataCleaner {

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        loadManager.onWalletsDeleted(userWalletIds)
    }
}