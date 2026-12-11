package com.tangem.data.txhistory.cleaner

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.store.datasource.txhistory.db.dao.EarnVaultTransactionDao
import com.tangem.store.datasource.txhistory.db.dao.HistorySyncStateDao
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class EarnVaultHistoryUserWalletDataCleanerTest {

    private val dao: EarnVaultTransactionDao = mockk(relaxUnitFun = true)
    private val historySyncStateDao: HistorySyncStateDao = mockk(relaxUnitFun = true)

    private val cleaner = EarnVaultHistoryUserWalletDataCleaner(dao = dao, historySyncStateDao = historySyncStateDao)

    @BeforeEach
    fun resetMocks() {
        clearMocks(dao, historySyncStateDao)
    }

    @Test
    fun `GIVEN deleted wallet WHEN clear THEN its vault transactions and sync state are removed`() = runTest {
        // Act
        cleaner.clear(listOf(UserWalletId("01")))

        // Assert
        coVerify(exactly = 1) { dao.delete(listOf("01")) }
        coVerify(exactly = 1) { historySyncStateDao.deleteByTypePrefix("EARN_VAULT:", listOf("01")) }
    }
}