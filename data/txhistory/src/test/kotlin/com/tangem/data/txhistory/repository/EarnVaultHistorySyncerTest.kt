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
    fun `GIVEN walk done WHEN head page has only skipped rows THEN stops and next sync walks again`() = runTest {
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
        coVerify(exactly = 1) { historySyncStateDao.upsert(walkUnfinishedState()) }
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

    @Test
    fun `GIVEN answer without syncedAt WHEN initial walk THEN stores walk done without delta cursor`() =
        runTest {
            // Arrange
            val first = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-01T10:00:00Z")
            val second = createEarnVaultTransactionDto(id = "b", updatedAt = "2026-12-02T06:00:00.500Z")
            val third = createEarnVaultTransactionDto(id = "c", updatedAt = "2026-11-30T10:00:00Z")
            stubInitialWalkDone(isDone = false)
            stubPage(cursor = null, items = listOf(first, second), nextCursor = "c1")
            stubPage(cursor = "c1", items = listOf(third), nextCursor = null)

            // Act
            val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

            // Assert
            assertEitherRight(actual)
            coVerify(exactly = 1) {
                historySyncStateDao.upsert(walkDoneState())
            }
        }

    @Test
    fun `GIVEN walk done and answer without syncedAt WHEN sync THEN delta cursor is not stored`() =
        runTest {
            // Arrange
            val head = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-01T10:00:00Z")
            val queued = createEarnVaultTransactionDto(
                id = "q1",
                type = EarnVaultTransactionTypeDto.WITHDRAW,
                status = EarnVaultTransactionStatusDto.COMPLETED,
                updatedAt = "2026-12-02T10:00:00Z",
            )
            stubInitialWalkDone(isDone = true)
            coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
            coEvery { dao.openIds(WALLET, NETWORK, ADDRESS, any()) } returns listOf("q1")
            stubPage(cursor = null, items = listOf(head), nextCursor = null)
            coEvery { api.getTransaction("q1") } returns ApiResponse.Success(queued)

            // Act
            val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

            // Assert
            assertEitherRight(actual)
            coVerify(exactly = 1) { dao.upsert(listOf(toEntity(queued))) }
            coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
            coVerify(exactly = 0) { historySyncStateDao.upsert(any()) }
        }

    @Test
    fun `GIVEN walk done and rows without updatedAt WHEN sync THEN delta cursor is not stored`() = runTest {
        // Arrange
        val head = createEarnVaultTransactionDto(id = "a")
        stubInitialWalkDone(isDone = true)
        coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
        stubPage(cursor = null, items = listOf(head), nextCursor = null)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN delta cursor WHEN sync THEN one delta request replaces head pass and open rows refresh`() = runTest {
        // Arrange
        val changed = createEarnVaultTransactionDto(
            id = "q1",
            type = EarnVaultTransactionTypeDto.WITHDRAW,
            status = EarnVaultTransactionStatusDto.COMPLETED,
            updatedAt = "2026-12-02T10:00:00Z",
        )
        stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
        stubDeltaPage(cursor = null, items = listOf(changed), nextCursor = null, syncedAt = SYNCED_AT)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { api.getTransactions(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(changed))) }
        coVerify(exactly = 1) { historySyncStateDao.updateDeltaCursor(SYNC_TYPE, WALLET, SYNCED_AT) }
        coVerify(exactly = 0) { dao.existingIds(any(), any()) }
        coVerify(exactly = 0) { dao.openIds(any(), any(), any(), any()) }
        coVerify(exactly = 0) { api.getTransaction(any()) }
    }

    @Test
    fun `GIVEN delta spans pages without syncedAt WHEN sync THEN pages with same updatedSince and keeps cursor`() =
        runTest {
            // Arrange
            val newer = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
            val older = createEarnVaultTransactionDto(id = "b", updatedAt = "2026-12-02T11:00:00Z")
            stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
            stubDeltaPage(cursor = null, items = listOf(older), nextCursor = "c1")
            stubDeltaPage(cursor = "c1", items = listOf(newer), nextCursor = null)

            // Act
            val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

            // Assert
            assertEitherRight(actual)
            coVerify(exactly = 1) { api.getTransactions(ADDRESS, NETWORK, null, 100, "c1", DELTA_CURSOR) }
            coVerify(exactly = 1) { dao.upsert(listOf(toEntity(older))) }
            coVerify(exactly = 1) { dao.upsert(listOf(toEntity(newer))) }
            coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
        }

    @Test
    fun `GIVEN delta fails on second page WHEN sync THEN returns Left and keeps delta cursor`() = runTest {
        // Arrange
        val changed = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
        stubDeltaPage(cursor = null, items = listOf(changed), nextCursor = "c1")
        coEvery {
            api.getTransactions(ADDRESS, NETWORK, null, 100, "c1", DELTA_CURSOR)
        } returns ApiResponse.Error(ApiResponseError.NetworkException()).cast()

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherLeft(actual, ApiResponseError.NetworkException())
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(changed))) }
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN delta has row of unknown vault WHEN sync THEN saves known rows and keeps delta cursor`() = runTest {
        // Arrange
        val known = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        val unknownVault = createEarnVaultTransactionDto(id = "b", vaultId = "new", updatedAt = "2026-12-02T11:00:00Z")
        stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
        stubDeltaPage(cursor = null, items = listOf(known, unknownVault), nextCursor = null)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(known))) }
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN delta row with malformed submittedAt WHEN sync THEN keeps delta cursor`() = runTest {
        // Arrange
        val malformed = createEarnVaultTransactionDto(
            id = "a",
            submittedAt = "yesterday",
            updatedAt = "2026-12-02T12:00:00Z",
        )
        stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
        stubDeltaPage(cursor = null, items = listOf(malformed), nextCursor = null, syncedAt = SYNCED_AT)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 0) { dao.upsert(any()) }
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN delta row with malformed updatedAt WHEN sync THEN row saved and cursor moves to syncedAt`() = runTest {
        // Arrange
        val valid = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        val malformed = createEarnVaultTransactionDto(id = "b", updatedAt = "tomorrow")
        stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
        stubDeltaPage(cursor = null, items = listOf(valid, malformed), nextCursor = null, syncedAt = SYNCED_AT)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(valid), toEntity(malformed))) }
        coVerify(exactly = 1) { historySyncStateDao.updateDeltaCursor(SYNC_TYPE, WALLET, SYNCED_AT) }
    }

    @Test
    fun `GIVEN walk has row of unknown vault WHEN initial walk THEN walk stays unfinished`() = runTest {
        // Arrange
        val known = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        val unknownVault = createEarnVaultTransactionDto(id = "b", vaultId = "new", updatedAt = "2026-12-02T11:00:00Z")
        stubInitialWalkDone(isDone = false)
        stubPage(cursor = null, items = listOf(known, unknownVault), nextCursor = null, syncedAt = SYNCED_AT)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(known))) }
        coVerify(exactly = 1) { historySyncStateDao.upsert(walkUnfinishedState()) }
    }

    @Test
    fun `GIVEN walk has row with malformed submittedAt WHEN initial walk THEN walk stays unfinished`() =
        runTest {
            // Arrange
            val known = createEarnVaultTransactionDto(id = "a")
            val malformed = createEarnVaultTransactionDto(id = "b", submittedAt = "yesterday")
            stubInitialWalkDone(isDone = false)
            stubPage(cursor = null, items = listOf(known, malformed), nextCursor = null, syncedAt = SYNCED_AT)

            // Act
            val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

            // Assert
            assertEitherRight(actual)
            coVerify(exactly = 1) { dao.upsert(listOf(toEntity(known))) }
            coVerify(exactly = 1) { historySyncStateDao.upsert(walkUnfinishedState()) }
        }

    @Test
    fun `GIVEN refreshed open row with malformed submittedAt WHEN walk THEN delta cursor is not stored`() = runTest {
        // Arrange
        val head = createEarnVaultTransactionDto(id = "a")
        val malformed = createEarnVaultTransactionDto(id = "q1", submittedAt = "yesterday")
        stubInitialWalkDone(isDone = true)
        coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
        coEvery { dao.openIds(WALLET, NETWORK, ADDRESS, any()) } returns listOf("q1")
        stubPage(cursor = null, items = listOf(head), nextCursor = null, syncedAt = SYNCED_AT)
        coEvery { api.getTransaction("q1") } returns ApiResponse.Success(malformed)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN refreshed open row of unknown vault WHEN walk THEN delta cursor is not stored`() = runTest {
        // Arrange
        val head = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        val unknownVault = createEarnVaultTransactionDto(id = "q1", vaultId = "new", updatedAt = "2026-12-02T11:00:00Z")
        stubInitialWalkDone(isDone = true)
        coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
        coEvery { dao.openIds(WALLET, NETWORK, ADDRESS, any()) } returns listOf("q1")
        stubPage(cursor = null, items = listOf(head), nextCursor = null, syncedAt = SYNCED_AT)
        coEvery { api.getTransaction("q1") } returns ApiResponse.Success(unknownVault)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN open row refresh fails WHEN walk THEN delta cursor is not stored`() = runTest {
        // Arrange
        val head = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        stubInitialWalkDone(isDone = true)
        coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
        coEvery { dao.openIds(WALLET, NETWORK, ADDRESS, any()) } returns listOf("q1")
        stubPage(cursor = null, items = listOf(head), nextCursor = null, syncedAt = SYNCED_AT)
        coEvery { api.getTransaction("q1") } returns ApiResponse.Error(ApiResponseError.NetworkException()).cast()

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN open row refresh answers not found WHEN walk THEN delta cursor is stored`() = runTest {
        // Arrange
        val head = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        val notFound = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.NOT_FOUND,
            message = null,
            errorBody = null,
        )
        stubInitialWalkDone(isDone = true)
        coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
        coEvery { dao.openIds(WALLET, NETWORK, ADDRESS, any()) } returns listOf("q1")
        stubPage(cursor = null, items = listOf(head), nextCursor = null, syncedAt = SYNCED_AT)
        coEvery { api.getTransaction("q1") } returns ApiResponse.Error(notFound).cast()

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { historySyncStateDao.updateDeltaCursor(SYNC_TYPE, WALLET, SYNCED_AT) }
    }

    @Test
    fun `GIVEN delta pages with syncedAt WHEN sync THEN stores syncedAt as delta cursor`() = runTest {
        // Arrange
        val changed = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        val older = createEarnVaultTransactionDto(id = "b", updatedAt = "2026-12-02T09:00:00Z")
        stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
        stubDeltaPage(cursor = null, items = listOf(older), nextCursor = "c1", syncedAt = SYNCED_AT)
        stubDeltaPage(cursor = "c1", items = listOf(changed), nextCursor = null, syncedAt = SYNCED_AT)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
        coVerify(exactly = 1) { historySyncStateDao.updateDeltaCursor(SYNC_TYPE, WALLET, SYNCED_AT) }
    }

    @Test
    fun `GIVEN delta answers syncedAt equal to delta cursor WHEN sync THEN delta cursor is not rewritten`() = runTest {
        // Arrange
        stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
        stubDeltaPage(cursor = null, items = emptyList(), nextCursor = null, syncedAt = DELTA_CURSOR)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN delta with syncedAt has row of unknown vault WHEN sync THEN keeps delta cursor`() = runTest {
        // Arrange
        val unknownVault = createEarnVaultTransactionDto(id = "b", vaultId = "new", updatedAt = "2026-12-02T11:00:00Z")
        stubInitialWalkDone(isDone = true, deltaCursor = DELTA_CURSOR)
        stubDeltaPage(cursor = null, items = listOf(unknownVault), nextCursor = null, syncedAt = SYNCED_AT)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN initial walk with syncedAt WHEN sync THEN stores walk done with syncedAt as delta cursor`() = runTest {
        // Arrange
        val first = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
        val second = createEarnVaultTransactionDto(id = "b", updatedAt = "2026-12-01T12:00:00Z")
        stubInitialWalkDone(isDone = false)
        stubPage(cursor = null, items = listOf(first), nextCursor = "c1", syncedAt = SYNCED_AT)
        stubPage(cursor = "c1", items = listOf(second), nextCursor = null, syncedAt = SYNCED_AT)

        // Act
        val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { historySyncStateDao.upsert(walkDoneState(deltaCursor = SYNCED_AT)) }
    }

    @Test
    fun `GIVEN no delta cursor and syncedAt in answer WHEN head has only known ids THEN stops and stores syncedAt`() =
        runTest {
            // Arrange
            val known = createEarnVaultTransactionDto(id = "a", updatedAt = "2026-12-02T12:00:00Z")
            stubInitialWalkDone(isDone = true)
            coEvery { dao.existingIds(WALLET, listOf("a")) } returns listOf("a")
            stubPage(cursor = null, items = listOf(known), nextCursor = "c1", syncedAt = SYNCED_AT)

            // Act
            val actual = syncer.sync(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS)

            // Assert
            assertEitherRight(actual)
            coVerify(exactly = 0) { api.getTransactions(ADDRESS, NETWORK, null, 100, "c1") }
            coVerify(exactly = 1) { historySyncStateDao.updateDeltaCursor(SYNC_TYPE, WALLET, SYNCED_AT) }
        }

    @Test
    fun `GIVEN operation id WHEN refreshTransaction THEN row upserted and sync state untouched`() = runTest {
        // Arrange
        val returned = createEarnVaultTransactionDto(
            id = "q1",
            type = EarnVaultTransactionTypeDto.WITHDRAW,
            status = EarnVaultTransactionStatusDto.RETURNED,
        )
        coEvery { api.getTransaction("q1") } returns ApiResponse.Success(returned)

        // Act
        val actual = syncer.refreshTransaction(USER_WALLET_ID, NETWORK, "0xABC", MARKETS, transactionId = "q1")

        // Assert
        assertEitherRight(actual)
        coVerify(exactly = 1) { dao.upsert(listOf(toEntity(returned))) }
        coVerify(exactly = 0) { historySyncStateDao.upsert(any()) }
        coVerify(exactly = 0) { historySyncStateDao.updateDeltaCursor(any(), any(), any()) }
    }

    @Test
    fun `GIVEN operation answers not found WHEN refreshTransaction THEN Left and nothing saved`() = runTest {
        // Arrange
        val notFound = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.NOT_FOUND,
            message = null,
            errorBody = null,
        )
        coEvery { api.getTransaction("q1") } returns ApiResponse.Error(notFound).cast()

        // Act
        val actual = syncer.refreshTransaction(USER_WALLET_ID, NETWORK, ADDRESS, MARKETS, transactionId = "q1")

        // Assert
        assertEitherLeft(actual, notFound)
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> ApiResponse.Error.cast(): ApiResponse<T> = this as ApiResponse<T>

    private fun stubPage(
        cursor: String?,
        items: List<EarnVaultTransactionDto>,
        nextCursor: String?,
        syncedAt: String? = null,
    ) {
        coEvery { api.getTransactions(ADDRESS, NETWORK, null, 100, cursor) } returns ApiResponse.Success(
            EarnVaultTransactionsResponse(items = items, nextCursor = nextCursor, syncedAt = syncedAt),
        )
    }

    private fun stubDeltaPage(
        cursor: String?,
        items: List<EarnVaultTransactionDto>,
        nextCursor: String?,
        syncedAt: String? = null,
    ) {
        coEvery {
            api.getTransactions(ADDRESS, NETWORK, null, 100, cursor, DELTA_CURSOR)
        } returns ApiResponse.Success(
            EarnVaultTransactionsResponse(items = items, nextCursor = nextCursor, syncedAt = syncedAt),
        )
    }

    private fun stubInitialWalkDone(isDone: Boolean, address: String = ADDRESS, deltaCursor: String? = null) {
        val state = HistorySyncStateEntity(
            type = "EARN_VAULT:$NETWORK:$address",
            userWalletId = WALLET,
            isInitialCompleted = true,
            afterCursor = null,
            deltaCursor = deltaCursor,
        )
        coEvery { historySyncStateDao.observe("EARN_VAULT:$NETWORK:$address", WALLET) } returns
            flowOf(state.takeIf { isDone })
    }

    private fun walkUnfinishedState() = walkDoneState().copy(isInitialCompleted = false)

    private fun walkDoneState(deltaCursor: String? = null) = HistorySyncStateEntity(
        type = SYNC_TYPE,
        userWalletId = WALLET,
        isInitialCompleted = true,
        afterCursor = null,
        deltaCursor = deltaCursor,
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
        const val SYNC_TYPE = "EARN_VAULT:ethereum:0xabc"
        const val DELTA_CURSOR = "2026-12-02T08:00:00Z"
        const val SYNCED_AT = "2026-12-02T10:30:00.123Z"
        val MARKET = MockEarnVault.createMarket(vaultId = VAULT_ID, networkId = NETWORK)
            .copy(wrappedTokenAddress = "0xweth")
        val MARKETS = listOf(
            MARKET,
            MockEarnVault.createMarket(vaultId = "other", networkId = "base"),
        )
    }
}