package com.tangem.domain.mcp.usecase

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.mcp.models.McpIntentHistoryItem
import com.tangem.domain.mcp.models.McpIntentHistoryPage
import com.tangem.domain.mcp.models.McpIntentStatus
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.wallet.UserWalletId
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.IOException

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetMcpIntentHistoryUseCaseTest {

    private val repository: McpRepository = mockk()
    private val useCase = GetMcpIntentHistoryUseCase(repository)

    @BeforeEach
    fun setUp() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN history page WHEN invoke THEN the session page is requested once and returned as is`() = runTest {
        // Arrange
        val expected = McpIntentHistoryPage(items = listOf(item("first"), item("second")), nextPage = 3, total = 45)
        coEvery { repository.getIntentHistory(WALLET_ID, SESSION_ID, 2, PAGE_SIZE) } returns Either.Right(expected)

        // Act
        val actual = useCase(walletId = WALLET_ID, sessionId = SESSION_ID, page = 2)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(expected))
        coVerify(exactly = 1) { repository.getIntentHistory(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN last page WHEN invoke THEN there is no next page`() = runTest {
        // Arrange
        val expected = McpIntentHistoryPage(items = listOf(item("mine")), nextPage = null, total = 1)
        coEvery { repository.getIntentHistory(WALLET_ID, SESSION_ID, 1, PAGE_SIZE) } returns Either.Right(expected)

        // Act
        val actual = useCase(walletId = WALLET_ID, sessionId = SESSION_ID, page = 1)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(expected))
    }

    @Test
    fun `GIVEN backend page fails WHEN invoke THEN the failure is returned`() = runTest {
        // Arrange
        val error = IOException()
        coEvery { repository.getIntentHistory(WALLET_ID, SESSION_ID, 2, PAGE_SIZE) } returns Either.Left(error)

        // Act
        val actual = useCase(walletId = WALLET_ID, sessionId = SESSION_ID, page = 2)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(error))
    }

    private fun item(id: String) = McpIntentHistoryItem(
        intentId = id,
        source = McpRequest.Intent.Source.Transaction(McpRequest.Intent.Source.Transaction.Type.SEND),
        status = McpIntentStatus.Created,
        sessionId = SESSION_ID,
        createdAtMillis = 0L,
    )

    private companion object {
        const val SESSION_ID = "session-id"
        const val PAGE_SIZE = 20
        val WALLET_ID = UserWalletId("aabbcc")
    }
}