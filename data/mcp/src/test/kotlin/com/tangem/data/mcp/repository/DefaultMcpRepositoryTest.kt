package com.tangem.data.mcp.repository

import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.lib.auth.session.WalletNotAuthorizedErrorParser
import org.junit.jupiter.params.provider.ValueSource
import com.tangem.domain.mcp.models.McpWalletNotLinkedException
import android.util.Base64
import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.core.utils.lceContent
import com.tangem.domain.core.utils.lceError
import com.tangem.domain.core.utils.lceLoading
import com.tangem.domain.mcp.models.McpDeviceVerification
import com.tangem.domain.mcp.models.McpDeviceVerificationResult
import com.tangem.domain.mcp.models.McpIntentHistoryItem
import com.tangem.domain.mcp.models.McpIntentHistoryPage
import com.tangem.domain.mcp.models.McpIntentStatus
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.mcp.models.McpSession
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.data.mcp.api.McpApi
import com.tangem.data.mcp.converter.McpClientConverter
import com.tangem.data.mcp.api.models.request.McpDeviceVerificationConsent
import com.tangem.data.mcp.api.models.response.McpDeviceVerificationResponse
import com.tangem.data.mcp.api.models.response.McpIntentHistoryItemResponse
import com.tangem.data.mcp.api.models.response.McpIntentHistoryMetaResponse
import com.tangem.data.mcp.api.models.response.McpIntentHistoryResponse
import com.tangem.data.mcp.api.models.response.McpSessionResponse
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Instant
import java.util.Base64 as JavaBase64
import com.tangem.data.mcp.api.models.response.McpDeviceVerificationResult as McpDeviceVerificationResultResponse

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultMcpRepositoryTest {

    private val mcpApi: McpApi = mockk()
    private val testScope = TestScope(UnconfinedTestDispatcher())
    private val appScope = object : AppCoroutineScope, CoroutineScope by testScope {}

    private val repository = createRepository()

    private fun createRepository() = DefaultMcpRepository(
        mcpApi = mcpApi,
        appScope = appScope,
        dispatchers = TestingCoroutineDispatcherProvider(),
        mcpClientConverter = McpClientConverter(),
        agentStore = mockk(),
        walletNotAuthorizedErrorParser = WalletNotAuthorizedErrorParser(NetworkJsonFactory.create()),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(mcpApi)
        mockkStatic(Base64::class)
        every { Base64.encodeToString(any(), any()) } answers { JavaBase64.getEncoder().encodeToString(firstArg()) }
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetDeviceVerification {

        @Test
        fun `GIVEN verification response WHEN getDeviceVerification THEN maps it field by field`() = runTest {
            // Arrange
            coEvery { mcpApi.getDeviceVerification(USER_CODE) } returns ApiResponse.Success(VERIFICATION_RESPONSE)

            // Act
            val actual = repository.getDeviceVerification(USER_CODE)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(VERIFICATION))
        }

        @Test
        fun `GIVEN api error WHEN getDeviceVerification THEN the cause is passed through`() = runTest {
            // Arrange
            coEvery { mcpApi.getDeviceVerification(USER_CODE) } returns apiError(NETWORK_ERROR)

            // Act
            val actual = repository.getDeviceVerification(USER_CODE)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(NETWORK_ERROR))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ApproveDeviceVerification {

        @Test
        fun `GIVEN approve succeeds WHEN approve THEN the session list is re-read`() = runTest {
            // Arrange
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))
            coEvery { mcpApi.approveDeviceVerification(any(), any(), any()) } returns
                ApiResponse.Success(McpDeviceVerificationResultResponse(isSuccess = true))

            // Act
            repository.approveDeviceVerification(verification = VERIFICATION, walletId = WALLET_ID)

            // Assert
            coVerify(exactly = 1) { mcpApi.getSessions() }
        }

        @ParameterizedTest
        @ValueSource(strings = ["{\"status\":403,\"code\":\"WALLET_NOT_AUTHORIZED\"}", "{\"status\":403}"])
        fun `GIVEN approve refused with 403 WHEN approve THEN only the wallet-not-authorized code means not linked`(
            body: String,
        ) = runTest {
            // Arrange
            coEvery { mcpApi.approveDeviceVerification(any(), any(), any()) } returns apiError(
                ApiResponseError.HttpException(
                    code = ApiResponseError.HttpException.Code.FORBIDDEN,
                    message = null,
                    errorBody = body,
                ),
            )

            // Act
            val actual = repository.approveDeviceVerification(verification = VERIFICATION, walletId = WALLET_ID)

            // Assert
            val isNotLinked = actual.leftOrNull() is McpWalletNotLinkedException
            assertThat(isNotLinked).isEqualTo(body.contains("WALLET_NOT_AUTHORIZED"))
        }

        @Test
        fun `GIVEN a verification WHEN approve THEN echoes the consent with a Base64 wallet id`() = runTest {
            // Arrange
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))
            coEvery { mcpApi.approveDeviceVerification(any(), any(), any()) } returns
                ApiResponse.Success(McpDeviceVerificationResultResponse(isSuccess = true))

            // Act
            val actual = repository.approveDeviceVerification(verification = VERIFICATION, walletId = WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(McpDeviceVerificationResult(isSuccess = true)))
            coVerify(exactly = 1) {
                mcpApi.approveDeviceVerification(
                    userCode = USER_CODE,
                    state = STATE,
                    consent = McpDeviceVerificationConsent(
                        clientId = CLIENT_ID,
                        scope = SCOPE,
                        walletId = BASE64_WALLET_ID,
                    ),
                )
            }
        }

        @Test
        fun `GIVEN service refuses WHEN approve THEN the refusal is a result, not a failure`() = runTest {
            // Arrange
            coEvery { mcpApi.approveDeviceVerification(any(), any(), any()) } returns
                ApiResponse.Success(McpDeviceVerificationResultResponse(isSuccess = false))

            // Act
            val actual = repository.approveDeviceVerification(verification = VERIFICATION, walletId = WALLET_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(McpDeviceVerificationResult(isSuccess = false)))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RejectDeviceVerification {

        @Test
        fun `GIVEN a verification WHEN reject THEN calls the api with its user code and state`() = runTest {
            // Arrange
            coEvery { mcpApi.rejectDeviceVerification(any(), any()) } returns ApiResponse.Success(Unit)

            // Act
            val actual = repository.rejectDeviceVerification(verification = VERIFICATION)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(Unit))
            coVerify(exactly = 1) {
                mcpApi.rejectDeviceVerification(userCode = USER_CODE, state = STATE)
            }
        }

        @Test
        fun `GIVEN api error WHEN reject THEN the cause is passed through`() = runTest {
            // Arrange
            coEvery { mcpApi.rejectDeviceVerification(any(), any()) } returns apiError(SERVER_ERROR)

            // Act
            val actual = repository.rejectDeviceVerification(verification = VERIFICATION)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(SERVER_ERROR))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Sessions {

        @Test
        fun `GIVEN sessions response WHEN getSessions THEN maps every session`() = runTest {
            // Arrange
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))

            // Act
            val actual = repository.getSessions().first()

            // Assert
            assertThat(actual).isEqualTo(listOf(SESSION).lceContent())
        }

        @Test
        fun `GIVEN an unparseable creation time WHEN getSessions THEN the session is still mapped`() = runTest {
            // Arrange
            val response = SESSION_RESPONSE.copy(createdAt = "not-a-date")
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(response))

            // Act
            val actual = repository.getSessions().first()

            // Assert
            assertThat(actual).isEqualTo(listOf(SESSION.copy(createdAtMillis = 0L)).lceContent())
        }

        @Test
        fun `GIVEN a read in flight WHEN getSessions collected again THEN the read is not duplicated`() = runTest {
            // Arrange
            val release = CompletableDeferred<Unit>()
            coEvery { mcpApi.getSessions() } coAnswers {
                release.await()
                ApiResponse.Success(listOf(SESSION_RESPONSE))
            }

            // Act
            repository.getSessions().first()
            repository.getSessions().first()
            release.complete(Unit)

            // Assert
            coVerify(exactly = 1) { mcpApi.getSessions() }
        }

        @Test
        fun `GIVEN the previous read finished WHEN getSessions collected again THEN the list is read again`() =
            runTest {
                // Arrange
                coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))

                // Act
                repository.getSessions().first()
                repository.getSessions().first()

                // Assert
                coVerify(exactly = 2) { mcpApi.getSessions() }
            }

        @Test
        fun `GIVEN nothing was read yet WHEN the read fails THEN the error is emitted instead of a list`() = runTest {
            // Arrange — a repository of its own, so no earlier test's list is already in place
            val repository = createRepository()
            coEvery { mcpApi.getSessions() } returns apiError(SERVER_ERROR)

            // Act
            val actual = repository.getSessions().first()

            // Assert
            assertThat(actual).isEqualTo(SERVER_ERROR.lceError())
        }

        @Test
        fun `GIVEN the list was read WHEN a later read fails THEN the list is kept`() = runTest {
            // Arrange
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))
            repository.getSessions().first()
            coEvery { mcpApi.getSessions() } returns apiError(SERVER_ERROR)

            // Act
            repository.reloadSessions()

            // Assert
            assertThat(repository.getSessions().first()).isEqualTo(listOf(SESSION).lceContent())
        }

        @Test
        fun `GIVEN the read failed WHEN reloadSessions THEN the list is read again and replaces the error`() =
            runTest {
                // Arrange
                coEvery { mcpApi.getSessions() } returns apiError(SERVER_ERROR)
                repository.getSessions().first()
                coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))

                // Act
                repository.reloadSessions()

                // Assert
                assertThat(repository.getSessions().first()).isEqualTo(listOf(SESSION).lceContent())
            }

        @Test
        fun `GIVEN no read has answered WHEN getSessions THEN it is loading`() = runTest {
            // Arrange — a repository of its own, so no earlier test's list is already in place
            val repository = createRepository()
            val release = CompletableDeferred<Unit>()
            coEvery { mcpApi.getSessions() } coAnswers {
                release.await()
                ApiResponse.Success(listOf(SESSION_RESPONSE))
            }

            // Act
            val actual = repository.getSessions().first()
            release.complete(Unit)

            // Assert
            assertThat(actual).isEqualTo(lceLoading<List<McpSession>>())
        }

        @Test
        fun `GIVEN revoke succeeds WHEN revokeSession THEN calls the api and re-reads the list`() = runTest {
            // Arrange
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))
            coEvery { mcpApi.revokeSession(any()) } returns ApiResponse.Success(Unit)
            repository.getSessions().first()

            // Act
            val actual = repository.revokeSession(SESSION_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(Unit))
            coVerify(exactly = 1) { mcpApi.revokeSession(sessionId = SESSION_ID) }
            coVerify(exactly = 2) { mcpApi.getSessions() }
        }

        @Test
        fun `GIVEN the reload fails WHEN revokeSession succeeds THEN the revoked session leaves the list`() = runTest {
            // Arrange
            coEvery { mcpApi.getSessions() } returns
                ApiResponse.Success(listOf(SESSION_RESPONSE, SECOND_SESSION_RESPONSE))
            coEvery { mcpApi.revokeSession(any()) } returns ApiResponse.Success(Unit)
            repository.getSessions().first()
            coEvery { mcpApi.getSessions() } returns apiError(SERVER_ERROR)

            // Act
            repository.revokeSession(SESSION_ID)

            // Assert
            val expected = listOf(SESSION.copy(id = SECOND_SESSION_ID)).lceContent()
            assertThat(repository.getSessions().first()).isEqualTo(expected)
        }

        @Test
        fun `GIVEN revoke fails WHEN revokeSession THEN the list is not re-read`() = runTest {
            // Arrange
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))
            coEvery { mcpApi.revokeSession(any()) } returns apiError(SERVER_ERROR)
            repository.getSessions().first()

            // Act
            repository.revokeSession(SESSION_ID)

            // Assert
            coVerify(exactly = 1) { mcpApi.getSessions() }
        }

        @Test
        fun `GIVEN api error WHEN revokeSession THEN the cause is passed through`() = runTest {
            // Arrange
            coEvery { mcpApi.revokeSession(any()) } returns apiError(SERVER_ERROR)

            // Act
            val actual = repository.revokeSession(SESSION_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(SERVER_ERROR))
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the session is already gone WHEN revokeSession THEN succeeds and re-reads the list`(
            code: ApiResponseError.HttpException.Code,
        ) = runTest {
            // Arrange
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(listOf(SESSION_RESPONSE))
            coEvery { mcpApi.revokeSession(any()) } returns apiError(httpError(code))
            repository.getSessions().first()

            // Act
            val actual = repository.revokeSession(SESSION_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Right(Unit))
            coVerify(exactly = 2) { mcpApi.getSessions() }
        }

        private fun provideTestModels() = listOf(
            ApiResponseError.HttpException.Code.NOT_FOUND,
            ApiResponseError.HttpException.Code.GONE,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RevokeAllSessions {

        @Test
        fun `GIVEN sessions of two wallets WHEN revokeAllSessions THEN every one of them is revoked`() = runTest {
            // Arrange
            givenSessions(SESSION_RESPONSE, SECOND_SESSION_RESPONSE, OTHER_WALLET_SESSION_RESPONSE)

            // Act
            repository.revokeAllSessions()

            // Assert
            coVerify(exactly = 1) { mcpApi.revokeSession(sessionId = SESSION_ID) }
            coVerify(exactly = 1) { mcpApi.revokeSession(sessionId = SECOND_SESSION_ID) }
            coVerify(exactly = 1) { mcpApi.revokeSession(sessionId = OTHER_WALLET_SESSION_ID) }
        }

        @Test
        fun `GIVEN two sessions WHEN revokeAllSessions THEN the list is re-read once`() = runTest {
            // Arrange
            givenSessions(SESSION_RESPONSE, SECOND_SESSION_RESPONSE)

            // Act
            repository.revokeAllSessions()

            // Assert
            coVerify(exactly = 2) { mcpApi.getSessions() }
        }

        @Test
        fun `GIVEN one revoke fails WHEN revokeAllSessions THEN the other is still revoked`() = runTest {
            // Arrange
            givenSessions(SESSION_RESPONSE, SECOND_SESSION_RESPONSE)
            coEvery { mcpApi.revokeSession(sessionId = SESSION_ID) } returns apiError(SERVER_ERROR)

            // Act
            repository.revokeAllSessions()

            // Assert
            coVerify(exactly = 1) { mcpApi.revokeSession(sessionId = SECOND_SESSION_ID) }
        }

        @Test
        fun `GIVEN no sessions WHEN revokeAllSessions THEN nothing is sent`() = runTest {
            // Arrange
            givenSessions()

            // Act
            repository.revokeAllSessions()

            // Assert
            coVerify(exactly = 0) { mcpApi.revokeSession(any()) }
            coVerify(exactly = 1) { mcpApi.getSessions() }
        }

        private suspend fun givenSessions(vararg sessions: McpSessionResponse) {
            coEvery { mcpApi.getSessions() } returns ApiResponse.Success(sessions.toList())
            coEvery { mcpApi.revokeSession(any()) } returns ApiResponse.Success(Unit)
            repository.getSessions().first()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> apiError(cause: ApiResponseError): ApiResponse<T> =
        ApiResponse.Error(cause) as ApiResponse<T>

    private fun httpError(code: ApiResponseError.HttpException.Code) =
        ApiResponseError.HttpException(code = code, message = null, errorBody = null)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetIntentHistory {

        @Test
        fun `GIVEN history page WHEN getIntentHistory THEN hex wallet id, session and one-based page are sent`() = runTest {
            // Arrange
            val walletId = UserWalletId("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
            coEvery {
                mcpApi.getIntentHistory(walletId.stringValue, SESSION_ID, page = 2, limit = 20)
            } returns ApiResponse.Success(
                McpIntentHistoryResponse(
                    items = listOf(
                        McpIntentHistoryItemResponse(
                            intentId = "intent-1",
                            source = "transaction",
                            type = "send",
                            status = "CREATED",
                            sessionId = SESSION_ID,
                            createdAt = "2026-09-30T08:15:42.317Z",
                        ),
                    ),
                    meta = McpIntentHistoryMetaResponse(total = 21, page = 2, limit = 20, hasNext = false),
                ),
            )

            // Act
            val actual = repository.getIntentHistory(walletId = walletId, sessionId = SESSION_ID, page = 2, limit = 20)

            // Assert
            val expected = McpIntentHistoryPage(
                items = listOf(
                    McpIntentHistoryItem(
                        intentId = "intent-1",
                        source = McpRequest.Intent.Source.Transaction(McpRequest.Intent.Source.Transaction.Type.SEND),
                        status = McpIntentStatus.Created,
                        sessionId = SESSION_ID,
                        createdAtMillis = 1_790_756_142_317L,
                    ),
                ),
                nextPage = null,
                total = 21,
            )
            assertThat(actual).isEqualTo(Either.Right(expected))
            coVerify(exactly = 1) { mcpApi.getIntentHistory(walletId.stringValue, SESSION_ID, page = 2, limit = 20) }
        }

        @Test
        fun `GIVEN api error WHEN getIntentHistory THEN the cause is passed through`() = runTest {
            // Arrange
            coEvery { mcpApi.getIntentHistory(any(), any(), any(), any()) } returns apiError(NETWORK_ERROR)

            // Act
            val actual = repository.getIntentHistory(walletId = WALLET_ID, sessionId = SESSION_ID, page = 1, limit = 20)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(NETWORK_ERROR))
        }
    }

    private companion object {
        const val USER_CODE = "WDJB-MJHT"
        const val CLIENT_ID = "mcp-client-42"
        const val ORIGIN = "claude.ai"
        const val CLIENT_NAME = "Claude Code"
        const val ICON_URL = "https://tangem.api/agents/claudeCode.png"
        const val SCOPE = "wallet:read wallet:sign"
        const val STATE = "state-token"
        const val SESSION_ID = "b3f1c0d2"
        const val SECOND_SESSION_ID = "c4a2d1e3"
        const val OTHER_WALLET_SESSION_ID = "d5b3e2f4"

        const val CREATED_AT = "2026-10-01T14:26:30.551455Z"
        val CREATED_AT_MILLIS: Long = Instant.parse(CREATED_AT).toEpochMilli()

        val WALLET_ID = UserWalletId(stringValue = "0A1B")
        val OTHER_WALLET_ID = UserWalletId(stringValue = "0C2D")
        val BASE64_WALLET_ID: String = JavaBase64.getEncoder().encodeToString(WALLET_ID.value)

        val NETWORK_ERROR = ApiResponseError.NetworkException()
        val SERVER_ERROR = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR,
            message = null,
            errorBody = null,
        )

        val VERIFICATION_RESPONSE = McpDeviceVerificationResponse(
            clientId = CLIENT_ID,
            clientOrigin = ORIGIN,
            clientName = CLIENT_NAME,
            clientIconUrl = ICON_URL,
            scope = SCOPE,
            state = STATE,
            userCode = USER_CODE,
        )

        val VERIFICATION = McpDeviceVerification(
            clientId = CLIENT_ID,
            clientOrigin = ORIGIN,
            clientName = CLIENT_NAME,
            clientIconUrl = ICON_URL,
            scope = SCOPE,
            state = STATE,
            userCode = USER_CODE,
        )

        val SESSION_RESPONSE = McpSessionResponse(
            id = SESSION_ID,
            walletId = WALLET_ID.stringValue,
            createdAt = CREATED_AT,
            clientId = CLIENT_ID,
            clientOrigin = ORIGIN,
            clientName = CLIENT_NAME,
            clientIconUrl = ICON_URL,
            scopes = listOf("wallet:read"),
            clientIp = "203.0.113.7",
            clientCountry = "DE",
            clientUserAgent = "claude-code/1.0.0",
        )

        val SECOND_SESSION_RESPONSE = SESSION_RESPONSE.copy(id = SECOND_SESSION_ID)

        val OTHER_WALLET_SESSION_RESPONSE = SESSION_RESPONSE.copy(
            id = OTHER_WALLET_SESSION_ID,
            walletId = OTHER_WALLET_ID.stringValue,
        )

        val SESSION = McpSession(
            id = SESSION_ID,
            walletId = WALLET_ID,
            createdAtMillis = CREATED_AT_MILLIS,
            clientId = CLIENT_ID,
            clientOrigin = ORIGIN,
            clientName = CLIENT_NAME,
            clientIconUrl = ICON_URL,
            scopes = listOf("wallet:read"),
            clientIp = "203.0.113.7",
            clientCountry = "DE",
            clientUserAgent = "claude-code/1.0.0",
        )
    }
}