package com.tangem.data.txhistory.csv

import com.tangem.domain.models.wallet.UserWalletId
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class CsvHistoryUserWalletDataCleanerTest {

    private val loadManager: DefaultCsvHistoryLoadManager = mockk()
    private val cleaner = CsvHistoryUserWalletDataCleaner(loadManager = loadManager)

    @BeforeEach
    fun resetMocks() {
        clearMocks(loadManager)
    }

    @Test
    fun `GIVEN deleted wallets WHEN clear THEN the load manager is told of all of them`() = runTest {
        // Arrange
        val userWalletIds = listOf(UserWalletId("0123456789abcdef"), UserWalletId("fedcba9876543210"))
        coEvery { loadManager.onWalletsDeleted(userWalletIds) } just Runs

        // Act
        cleaner.clear(userWalletIds)

        // Assert
        coVerify(exactly = 1) { loadManager.onWalletsDeleted(userWalletIds) }
    }
}