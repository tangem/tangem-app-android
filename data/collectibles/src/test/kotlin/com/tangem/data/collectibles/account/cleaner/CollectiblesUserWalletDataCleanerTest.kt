package com.tangem.data.collectibles.account.cleaner

import com.tangem.domain.collectibles.delegate.CollectiblesSessionKey
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.collectibles.activitylog.CollectiblesActivityLogRepository
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWalletId
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class CollectiblesUserWalletDataCleanerTest {

    private val accountRepository: CollectiblesAccountRepository = mockk(relaxUnitFun = true)
    private val sessionKey: CollectiblesSessionKey = mockk(relaxUnitFun = true)
    private val inventoryRepository: CollectiblesInventoryRepository = mockk(relaxUnitFun = true)
    private val activityLogRepository: CollectiblesActivityLogRepository = mockk(relaxUnitFun = true)

    private val cleaner = CollectiblesUserWalletDataCleaner(
        accountRepository = accountRepository,
        sessionKey = sessionKey,
        inventoryRepository = inventoryRepository,
        activityLogRepository = activityLogRepository,
    )

    private val walletIds = listOf(UserWalletId("011"), UserWalletId("022"))

    @Test
    fun `GIVEN deleted wallets WHEN clear THEN their account record, session key, inventory and activity log are removed`() = runTest {
        // Act
        cleaner.clear(walletIds)

        // Assert
        coVerify(exactly = 1) {
            accountRepository.clearAccount(walletIds[0])
            accountRepository.clearAccount(walletIds[1])
            sessionKey.forget(AccountId.forCollectiblesAccount(userWalletId = walletIds[0]))
            sessionKey.forget(AccountId.forCollectiblesAccount(userWalletId = walletIds[1]))
            inventoryRepository.clear(walletIds)
            activityLogRepository.clear(walletIds)
        }
    }

    @Test
    fun `GIVEN the record fails for one wallet WHEN clear THEN its session key and the other wallet are still cleared`() =
        runTest {
            // Arrange
            coEvery { accountRepository.clearAccount(walletIds[0]) } throws IllegalStateException("disk")

            // Act
            cleaner.clear(walletIds)

            // Assert
            coVerify(exactly = 1) {
                sessionKey.forget(AccountId.forCollectiblesAccount(userWalletId = walletIds[0]))
                accountRepository.clearAccount(walletIds[1])
                inventoryRepository.clear(walletIds)
            }
        }
}