package com.tangem.domain.collectibles.activitylog

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectibleActivityEventsPage
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.wallet.UserWalletId
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

internal class CollectibleHistoryEventsLoaderTest {

    private val repository: CollectiblesActivityLogRepository = mockk()

    private val loader = CollectibleHistoryEventsLoader(
        userWalletId = USER_WALLET_ID,
        repository = repository,
        pageSize = PAGE_SIZE,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN no lower bound WHEN events are asked for THEN every page is read`() = runTest {
        // Arrange
        val newer = createEvent(id = "newer", hoursAgo = 1)
        val older = createEvent(id = "older", hoursAgo = 5)
        stubPage(cursor = null, events = listOf(newer), nextCursor = "c1")
        stubPage(cursor = "c1", events = listOf(older), nextCursor = null)

        // Act
        val actual = loader.eventsSince(from = null)

        // Assert
        assertThat(actual).isEqualTo(listOf(newer, older).right())
    }

    @Test
    fun `GIVEN the first page reaches past the bound WHEN events are asked for THEN only it is read`() = runTest {
        // Arrange
        val inside = createEvent(id = "inside", hoursAgo = 1)
        val outside = createEvent(id = "outside", hoursAgo = 5)
        stubPage(cursor = null, events = listOf(inside, outside), nextCursor = "c1")

        // Act
        val actual = loader.eventsSince(from = hoursAgo(2))

        // Assert
        assertThat(actual).isEqualTo(listOf(inside).right())
        coVerify(exactly = 1) { repository.getHistoryEventsPage(any(), any(), any()) }
    }

    @Test
    fun `GIVEN the first page ends above the bound WHEN events are asked for THEN older pages are read`() = runTest {
        // Arrange
        val first = createEvent(id = "first", hoursAgo = 1)
        val second = createEvent(id = "second", hoursAgo = 3)
        val beyond = createEvent(id = "beyond", hoursAgo = 6)
        stubPage(cursor = null, events = listOf(first), nextCursor = "c1")
        stubPage(cursor = "c1", events = listOf(second, beyond), nextCursor = "c2")

        // Act
        val actual = loader.eventsSince(from = hoursAgo(4))

        // Assert
        assertThat(actual).isEqualTo(listOf(first, second).right())
        coVerify(exactly = 0) { repository.getHistoryEventsPage(any(), cursor = "c2", any()) }
    }

    @Test
    fun `GIVEN a window already covered WHEN events are asked for again THEN nothing is requested`() = runTest {
        // Arrange
        stubPage(cursor = null, events = listOf(createEvent(id = "old", hoursAgo = 5)), nextCursor = "c1")
        loader.eventsSince(from = hoursAgo(2))

        // Act
        loader.eventsSince(from = hoursAgo(3))

        // Assert
        coVerify(exactly = 1) { repository.getHistoryEventsPage(any(), any(), any()) }
    }

    @Test
    fun `GIVEN loaded events WHEN reset THEN the next ask reads from the newest page again`() = runTest {
        // Arrange
        stubPage(cursor = null, events = listOf(createEvent(id = "old", hoursAgo = 5)), nextCursor = "c1")
        loader.eventsSince(from = hoursAgo(2))

        // Act
        loader.reset()
        loader.eventsSince(from = hoursAgo(2))

        // Assert
        coVerify(exactly = 2) { repository.getHistoryEventsPage(USER_WALLET_ID, cursor = null, limit = PAGE_SIZE) }
    }

    @Test
    fun `GIVEN an older page fails WHEN asked again THEN reading resumes from that page`() = runTest {
        // Arrange
        val error = CollectiblesError.Api(IllegalStateException("offline"))
        val first = createEvent(id = "first", hoursAgo = 1)
        val older = createEvent(id = "older", hoursAgo = 5)
        stubPage(cursor = null, events = listOf(first), nextCursor = "c1")
        coEvery { repository.getHistoryEventsPage(USER_WALLET_ID, cursor = "c1", limit = PAGE_SIZE) } returnsMany
            listOf(error.left(), CollectibleActivityEventsPage(events = listOf(older), nextCursor = null).right())

        // Act
        val failed = loader.eventsSince(from = hoursAgo(2))
        val retried = loader.eventsSince(from = hoursAgo(2))

        // Assert
        assertThat(failed).isEqualTo(error.left())
        assertThat(retried).isEqualTo(listOf(first).right())
        coVerify(exactly = 1) { repository.getHistoryEventsPage(USER_WALLET_ID, cursor = null, limit = PAGE_SIZE) }
    }

    @Test
    fun `GIVEN a page repeats a cursor WHEN events are asked for THEN reading stops with what was read`() = runTest {
        // Arrange
        val first = createEvent(id = "first", hoursAgo = 1)
        val second = createEvent(id = "second", hoursAgo = 2)
        stubPage(cursor = null, events = listOf(first), nextCursor = "c1")
        stubPage(cursor = "c1", events = listOf(second), nextCursor = "c1")

        // Act
        val actual = loader.eventsSince(from = hoursAgo(5))

        // Assert
        assertThat(actual).isEqualTo(listOf(first, second).right())
        coVerify(exactly = 1) { repository.getHistoryEventsPage(any(), cursor = "c1", any()) }
    }

    @Test
    fun `GIVEN a page left empty by the converter WHEN events are asked for THEN older pages are still read`() =
        runTest {
            // Arrange
            val first = createEvent(id = "first", hoursAgo = 1)
            val older = createEvent(id = "older", hoursAgo = 6)
            stubPage(cursor = null, events = listOf(first), nextCursor = "c1")
            stubPage(cursor = "c1", events = emptyList(), nextCursor = "c2")
            stubPage(cursor = "c2", events = listOf(older), nextCursor = "c3")

            // Act
            val actual = loader.eventsSince(from = hoursAgo(5))

            // Assert
            assertThat(actual).isEqualTo(listOf(first).right())
            coVerify(exactly = 1) { repository.getHistoryEventsPage(any(), cursor = "c2", any()) }
        }

    private fun stubPage(cursor: String?, events: List<CollectibleActivityEvent>, nextCursor: String?) {
        coEvery { repository.getHistoryEventsPage(USER_WALLET_ID, cursor = cursor, limit = PAGE_SIZE) } returns
            CollectibleActivityEventsPage(events = events, nextCursor = nextCursor).right()
    }

    private fun createEvent(id: String, hoursAgo: Long) = CollectibleActivityEvent.PackPurchased(
        id = id,
        occurredAt = hoursAgo(hoursAgo),
        txId = id,
        txHash = id,
        amount = BigDecimal("51"),
        machineName = "Machine",
    )

    private fun hoursAgo(hours: Long): Instant = NOW.minus(Duration.ofHours(hours))

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val PAGE_SIZE = 100
        val NOW: Instant = Instant.parse("2026-11-30T12:00:00Z")
    }
}