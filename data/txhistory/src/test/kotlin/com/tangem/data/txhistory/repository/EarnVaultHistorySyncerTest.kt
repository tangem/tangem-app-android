package com.tangem.data.txhistory.repository

import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.txhistory.repository.converter.EarnVaultTransactionEntityConverter
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.earnvault.EarnVaultApi
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStatusDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionTypeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionsResponse
import com.tangem.store.datasource.txhistory.db.dao.EarnVaultTransactionDao
import com.tangem.store.datasource.txhistory.db.dao.HistorySyncStateDao
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import com.tangem.store.datasource.txhistory.db.entity.sync.HistorySyncStateEntity
import com.tangem.test.core.assertEitherLeft
import com.tangem.test.core.assertEitherRight
import com.tangem.test.mock.MockAccounts
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class EarnVaultHistorySyncerTest {

    private val api: EarnVaultApi = mockk()
    private val dao: EarnVaultTransactionDao = mockk(relaxUnitFun = true)
    private val historySyncStateDao: HistorySyncStateDao = mockk(relaxUnitFun = true)

    private val syncer = EarnVaultHistorySyncer(api = api, dao = dao, historySyncStateDao = historySyncStateDao)

    @BeforeEach
    fun resetMocks() {
        clearMocks(api, dao, historySyncStateDao)
        coEvery { dao.openIds(any(), any(), any(), any()) } returns emptyList()
    }

    @Test
    fun `GIVEN initial walk not done WHEN sync THEN pages until nextCursor is null and stores walk done`() = runTest {
        // Arrange
        val first = createEarnVaultTransactionDto(id = "a")
        val second = createEarnVaultTransactionDto(id = "b")
        stubInitialWalkDone(isDone = false)
        stubPage(cursor = null, items = listOf(first), nextCursor = "c1")
        stubPage(cursor = "c1", items = listOf(second), nextCursor = null)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { api.getTransactions(ADDRESS, NETWORK, null, 100, null) }
        coVerify(exactly = 1) { api.getTransactions(ADDRESS, NETWORK, null, 100, "c1") }
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(first))) }
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(second))) }
        coVerify(exactly = 0) { dao.existingIds(any(), any()) }
        coVerify(exactly = 1) { historySyncStateDao.upsert(walkDoneState()) }
    }

    @Test
    fun `GIVEN first walk failed after page one WHEN next sync THEN walks every page and stores walk done`() =
        runTest {
            // Arrange
            val first = createEarnVaultTransactionDto(id = "a")
            val second = createEarnVaultTransactionDto(id = "b")
            stubInitialWalkDone(isDone = false)
            coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
            stubPage(cursor = null, items = listOf(first), nextCursor = "c1")
            coEvery {
                api.getTransactions(ADDRESS, NETWORK, null, 100, "c1")
            } returns ApiResponse.Error(ApiResponseError.NetworkException()).cast()
            val failed = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)
            stubPage(cursor = "c1", items = listOf(second), nextCursor = null)

            // Act
            val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

            // Assert
            assertEitherLeft(failed, ApiResponseError.NetworkException())
            assertEitherRight(actual)
            coVerify(exactly = 2) { api.getTransactions(ADDRESS, NETWORK, null, 100, "c1") }
            coVerify(exactly = 1) { dao.upsert(listOf(toEntity(second))) }
            coVerify(exactly = 0) { dao.existingIds(any(), any()) }
            coVerify(exactly = 1) { historySyncStateDao.upsert(any()) }
            coVerify(exactly = 1) { historySyncStateDao.upsert(walkDoneState()) }
        }

    @Test
    fun `GIVEN initial walk done WHEN head page has only known ids THEN stops after first page`() = runTest {
        // Arrange
        val known = createEarnVaultTransactionDto(id = "a")
        stubInitialWalkDone(isDone = true)
        coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
        stubPage(cursor = null, items = listOf(known), nextCursor = "c1")

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { api.getTransactions(any(), any(), any(), any(), any()) }
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(known))) }
        coVerify(exactly = 0) { historySyncStateDao.upsert(any()) }
    }

    @Test
    fun `GIVEN initial walk done WHEN head page has new ids THEN goes on to the next page`() = runTest {
        // Arrange
        val fresh = createEarnVaultTransactionDto(id = "new")
        val known = createEarnVaultTransactionDto(id = "old")
        stubInitialWalkDone(isDone = true)
        coEvery { dao.existingIds(WALLET, listOf("new")) } returns emptyList()
        coEvery { dao.existingIds(WALLET, listOf("old")) } returns listOf("old")
        stubPage(cursor = null, items = listOf(fresh), nextCursor = "c1")
        stubPage(cursor = "c1", items = listOf(known), nextCursor = "c2")

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 2) { api.getTransactions(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { api.getTransactions(any(), any(), any(), any(), "c2") }
    }

    @Test
    fun `GIVEN open row not on head pages WHEN sync THEN refreshes it by id`() = runTest {
        // Arrange
        val head = createEarnVaultTransactionDto(id = "a", status = EarnVaultTransactionStatusDto.SUBMITTED)
        val queued = createEarnVaultTransactionDto(
            id = "q1",
            type = EarnVaultTransactionTypeDto.WITHDRAW,
            status = EarnVaultTransactionStatusDto.COMPLETED,
        )
        stubInitialWalkDone(isDone = true)
        coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
        coEvery {
            dao.openIds(WALLET, NETWORK, ADDRESS, listOf("SUBMITTED", "WITHDRAWAL_IN_PROGRESS"))
        } returns listOf("a", "q1")
        stubPage(cursor = null, items = listOf(head), nextCursor = null)
        coEvery { api.getTransaction("q1") } returns ApiResponse.Success(queued)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { api.getTransaction("q1") }
        coVerify(exactly = 0) { api.getTransaction("a") }
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(queued))) }
    }

    @Test
    fun `GIVEN refresh of one open id fails WHEN sync THEN other open ids are still refreshed and sync is Right`() =
        runTest {
            // Arrange
            val queued = createEarnVaultTransactionDto(
                id = "q2",
                type = EarnVaultTransactionTypeDto.WITHDRAW,
                status = EarnVaultTransactionStatusDto.COMPLETED,
            )
            stubInitialWalkDone(isDone = true)
            coEvery {
                dao.openIds(WALLET, NETWORK, ADDRESS, listOf("SUBMITTED", "WITHDRAWAL_IN_PROGRESS"))
            } returns listOf("q1", "q2")
            stubPage(cursor = null, items = emptyList(), nextCursor = null)
            coEvery { api.getTransaction("q1") } returns ApiResponse.Error(ApiResponseError.NetworkException()).cast()
            coEvery { api.getTransaction("q2") } returns ApiResponse.Success(queued)

            // Act
            val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

            // Assert
            assertEitherRight(actual)
            coVerify(exactly = 1) { api.getTransaction("q1") }
            coVerify(exactly = 1) { api.getTransaction("q2") }
            coVerify(exactly = 1) { dao.upsert(listOf(toEntity(queued))) }
        }

    @Test
    fun `GIVEN initial walk done WHEN head page has only skipped rows THEN stops after first page`() = runTest {
        // Arrange
        val unknownVault = createEarnVaultTransactionDto(id = "x", vaultId = "other")
        stubInitialWalkDone(isDone = true)
        stubPage(cursor = null, items = listOf(unknownVault), nextCursor = "c1")

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { api.getTransactions(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.existingIds(any(), any()) }
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `GIVEN row of unknown vault WHEN sync THEN row is skipped and others saved`() = runTest {
        // Arrange
        val known = createEarnVaultTransactionDto(id = "a")
        val unknownVault = createEarnVaultTransactionDto(id = "b", vaultId = "other")
        stubInitialWalkDone(isDone = false)
        stubPage(cursor = null, items = listOf(known, unknownVault), nextCursor = null)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(known))) }
    }

    @Test
    fun `GIVEN api error WHEN sync THEN returns Left and saves nothing`() = runTest {
        // Arrange
        stubInitialWalkDone(isDone = false)
        coEvery {
            api.getTransactions(ADDRESS, NETWORK, null, 100, null)
        } returns ApiResponse.Error(ApiResponseError.NetworkException()).cast()

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherLeft(actual, ApiResponseError.NetworkException())
        coVerify(exactly = 0) { dao.upsert(any()) }
        coVerify(exactly = 0) { historySyncStateDao.upsert(any()) }
    }

    @Test
    fun `GIVEN another address of same network WHEN sync THEN queries use own address`() = runTest {
        // Arrange
        val other = "0xaaa"
        stubInitialWalkDone(isDone = false, address = other)
        coEvery { api.getTransactions(other, NETWORK, null, 100, null) } returns ApiResponse.Success(
            EarnVaultTransactionsResponse(items = emptyList(), nextCursor = null),
        )

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, "0xAAA", MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { historySyncStateDao.observe("EARN_VAULT:ethereum:0xaaa", WALLET) }
        coVerify(exactly = 1) { api.getTransactions(other, NETWORK, null, 100, null) }
        coVerify(exactly = 1) { dao.openIds(WALLET, NETWORK, other, any()) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> ApiResponse.Error.cast(): ApiResponse<T> = this as ApiResponse<T>

    private fun stubPage(cursor: String?, items: List<EarnVaultTransactionDto>, nextCursor: String?) {
        coEvery { api.getTransactions(ADDRESS, NETWORK, null, 100, cursor) } returns ApiResponse.Success(
            EarnVaultTransactionsResponse(items = items, nextCursor = nextCursor),
        )
    }

    private fun stubInitialWalkDone(isDone: Boolean, address: String = ADDRESS) {
        val state = HistorySyncStateEntity(
            type = "EARN_VAULT:$NETWORK:$address",
            userWalletId = WALLET,
            isInitialCompleted = true,
            afterCursor = null,
            deltaCursor = null,
        )
        coEvery { historySyncStateDao.observe("EARN_VAULT:$NETWORK:$address", WALLET) } returns
            flowOf(state.takeIf { isDone })
    }

    private fun walkDoneState() = HistorySyncStateEntity(
        type = "EARN_VAULT:ethereum:0xabc",
        userWalletId = WALLET,
        isInitialCompleted = true,
        afterCursor = null,
        deltaCursor = null,
    )

    private fun toEntity(dto: EarnVaultTransactionDto): EarnVaultTransactionEntity {
        val input = EarnVaultTransactionEntityConverter.Input(
            dto = dto,
            userWalletId = USER_WALLET_ID,
            address = ADDRESS,
            market = MARKET,
        )
        return requireNotNull(EarnVaultTransactionEntityConverter().convert(input))
    }

    private companion object {
        val USER_WALLET_ID: UserWalletId = MockAccounts.userWalletId
        val WALLET = USER_WALLET_ID.stringValue
        const val NETWORK = "ethereum"
        const val ADDRESS = "0xabc"
        const val VAULT_ID = "gteth"
        val MARKET = MockEarnVault.createMarket(vaultId = VAULT_ID, networkId = NETWORK)
            .copy(wrappedTokenAddress = "0xweth")
        val MARKETS = listOf(
            MARKET,
            MockEarnVault.createMarket(vaultId = "other", networkId = "base"),
        )
    }
}