package com.tangem.features.walletconnect.connections.model

import android.text.format.DateFormat
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.core.utils.lceContent
import com.tangem.domain.mcp.models.McpSession
import com.tangem.domain.mcp.models.analytics.McpSessionsAnalyticsEvent
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.mcp.api.McpFeatureToggles
import com.tangem.features.walletconnect.connections.components.McpSessionInfoComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.IOException
import com.tangem.core.ui.R as CoreUiR

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class McpSessionInfoModelTest {

    private val mcpRepository: McpRepository = mockk()
    private val mcpFeatureToggles: McpFeatureToggles = mockk()
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val callback: McpSessionInfoComponent.ModelCallback = mockk(relaxed = true)

    @BeforeAll
    fun mockDateFormat() {
        // DateTimeFormatters delegates to android.text.format.DateFormat, an Android stub unavailable on the JVM
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } answers { secondArg() }
    }

    @AfterAll
    fun unmockDateFormat() {
        unmockkStatic(DateFormat::class)
    }

    @BeforeEach
    fun setUp() {
        clearMocks(mcpRepository, mcpFeatureToggles, messageSender, analytics, callback)
        every { mcpRepository.getSessions() } returns flowOf(listOf(session()).lceContent())
        every { mcpFeatureToggles.isIntentsHistoryEnabled } returns true
    }

    @Test
    fun `GIVEN revoke succeeds WHEN revoke clicked THEN agent disconnected is sent`() = runTest {
        // Arrange
        coEvery { mcpRepository.revokeSession(SESSION_ID) } returns Unit.right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value!!.onRevokeClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analytics.send(McpSessionsAnalyticsEvent.AgentDisconnected(session())) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN revoke succeeds WHEN revoke clicked THEN connection revoked snackbar is shown`() = runTest {
        // Arrange
        coEvery { mcpRepository.revokeSession(SESSION_ID) } returns Unit.right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value!!.onRevokeClick()
        advanceUntilIdle()

        // Assert
        val message = slot<SnackbarMessage>()
        verify(exactly = 1) { messageSender.send(capture(message)) }
        assertThat(message.captured.message).isEqualTo(resourceReference(R.string.mcp_session_revoked))
        assertThat(message.captured.startIconId).isEqualTo(CoreUiR.drawable.ic_success_20)
        assertThat(message.captured.isIconTinted).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN session loaded WHEN intents history clicked THEN history of this session is opened`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value!!.onIntentsHistoryClick!!()

        // Assert
        verify(exactly = 1) { callback.onOpenIntentsHistory(session()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN session loaded WHEN intents history clicked THEN intents history button is sent`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value!!.onIntentsHistoryClick!!()

        // Assert
        verify(exactly = 1) { analytics.send(McpSessionsAnalyticsEvent.ButtonIntentsHistory(session())) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN history toggle WHEN session loaded THEN entry point is available only when enabled`(
        isEnabled: Boolean,
    ) = runTest {
        // Arrange
        every { mcpFeatureToggles.isIntentsHistoryEnabled } returns isEnabled

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value!!.onIntentsHistoryClick != null).isEqualTo(isEnabled)
        model.onDestroy()
    }

    private fun provideTestModels() = listOf(true, false)

    @Test
    fun `GIVEN revocation in progress WHEN intents history clicked THEN history is not opened`() = runTest {
        // Arrange
        val gate = CompletableDeferred<Unit>()
        coEvery { mcpRepository.revokeSession(SESSION_ID) } coAnswers {
            gate.await()
            Unit.right()
        }
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.uiState.value!!.onRevokeClick()
        advanceUntilIdle()

        // Act
        model.uiState.value!!.onIntentsHistoryClick?.invoke()

        // Assert
        verify(exactly = 0) { callback.onOpenIntentsHistory(any()) }
        verify(exactly = 0) { analytics.send(any<McpSessionsAnalyticsEvent.ButtonIntentsHistory>()) }
        gate.complete(Unit)
        advanceUntilIdle()
        model.onDestroy()
    }

    @Test
    fun `GIVEN revoke fails WHEN revoke clicked THEN nothing is sent`() = runTest {
        // Arrange
        coEvery { mcpRepository.revokeSession(SESSION_ID) } returns IOException().left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value!!.onRevokeClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analytics.send(any()) }
        model.onDestroy()
    }

    private fun createModel(testScope: TestScope) = McpSessionInfoModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        mcpRepository = mcpRepository,
        mcpFeatureToggles = mcpFeatureToggles,
        messageSender = messageSender,
        analytics = analytics,
        paramsContainer = MutableParamsContainer(
            McpSessionInfoComponent.Params(
                sessionId = SESSION_ID,
                walletName = "Wallet",
                callback = callback,
                onDismiss = {},
            ),
        ),
    )

    private fun session() = McpSession(
        id = SESSION_ID,
        walletId = UserWalletId("aabbcc"),
        createdAtMillis = 0L,
        clientId = "client-id",
        clientOrigin = AGENT_ORIGIN,
        clientName = "Claude",
        clientIconUrl = null,
        scopes = emptyList(),
        clientIp = null,
        clientCountry = null,
        clientUserAgent = null,
    )

    private companion object {
        const val SESSION_ID = "session-id"
        const val AGENT_ORIGIN = "claude.ai"
    }
}