package com.tangem.features.walletconnect.connections.model

import android.text.format.DateFormat
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.mcp.McpRequestService
import com.tangem.domain.mcp.models.McpIntentHistoryItem
import com.tangem.domain.mcp.models.McpIntentHistoryPage
import com.tangem.domain.mcp.models.McpIntentStatus
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.mcp.models.analytics.McpIntentHistoryAnalyticsEvent
import com.tangem.domain.mcp.usecase.GetMcpIntentHistoryUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.walletconnect.connections.components.McpIntentsHistoryComponent
import com.tangem.features.walletconnect.connections.entity.McpIntentsHistoryUM
import com.tangem.features.walletconnect.impl.R
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class McpIntentsHistoryModelTest {

    private val getMcpIntentHistoryUseCase: GetMcpIntentHistoryUseCase = mockk()
    private val mcpRequestService: McpRequestService = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val callback: McpIntentsHistoryComponent.ModelCallback = mockk(relaxed = true)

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
        clearMocks(getMcpIntentHistoryUseCase, mcpRequestService, messageSender, analytics, callback)
    }

    @Test
    fun `GIVEN model created WHEN history is loading THEN shimmer is shown`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = emptyList(), nextPage = null).right()

        // Act
        val model = createModel(testScope = this)

        // Assert
        assertThat(model.uiState.value.content).isEqualTo(McpIntentsHistoryUM.Content.Loading)
        model.onDestroy()
    }

    @Test
    fun `GIVEN more pages WHEN loaded THEN rows are shown without connection row and next page is ready`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = 2).right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        assertThat(content.groups.flatMap { it.rows }.map { it.key }).containsExactly("first")
        assertThat(content.nextPage).isInstanceOf(McpIntentsHistoryUM.NextPage.Ready::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN last page WHEN loaded THEN connection row closes the list and there is no next page`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = null).right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        assertThat(content.groups.flatMap { it.rows }.map { it.kind })
            .containsExactly(McpIntentsHistoryUM.Kind.Swap, McpIntentsHistoryUM.Kind.AgentConnected).inOrder()
        assertThat(content.nextPage).isEqualTo(McpIntentsHistoryUM.NextPage.End)
        model.onDestroy()
    }

    @Test
    fun `GIVEN next page is ready WHEN load more THEN the following page is appended`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = 2).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) } returns
            page(items = listOf(intent("second")), nextPage = null).right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        val ready = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
        (ready as McpIntentsHistoryUM.NextPage.Ready).onLoadMore()
        advanceUntilIdle()

        // Assert
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        assertThat(content.groups.flatMap { it.rows }.map { it.key })
            .containsExactly("first", "second", "agentConnected").inOrder()
        coVerify(exactly = 1) { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN empty filtered pages WHEN loading more THEN continuation advances until matching intents`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = emptyList(), nextPage = 2).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) } returns
            page(items = emptyList(), nextPage = 3).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 3) } returns
            page(items = listOf(intent("matching")), nextPage = null).right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        val first = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
        (first as McpIntentsHistoryUM.NextPage.Ready).onLoadMore()
        advanceUntilIdle()
        val next = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
        (next as McpIntentsHistoryUM.NextPage.Ready).onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(first).isNotEqualTo(next)
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        assertThat(content.groups.flatMap { it.rows }.map { it.key })
            .containsExactly("matching", "agentConnected").inOrder()
        assertThat(content.nextPage).isEqualTo(McpIntentsHistoryUM.NextPage.End)
        coVerify(exactly = 1) { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) }
        coVerify(exactly = 1) { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 3) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN overlapping pages WHEN next page loaded THEN each intent appears only once`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first"), intent("second")), nextPage = 2).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) } returns
            page(items = listOf(intent("second"), intent("third")), nextPage = 3).right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        val ready = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
        (ready as McpIntentsHistoryUM.NextPage.Ready).onLoadMore()
        advanceUntilIdle()

        // Assert
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        assertThat(content.groups.flatMap { it.rows }.map { it.key })
            .containsExactly("first", "second", "third").inOrder()
        coVerify(exactly = 1) { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN intent row WHEN clicked THEN intent is requested for the history wallet`(
        source: McpRequest.Intent.Source,
    ) = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first", source = source)), nextPage = null).right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        content.groups.first().rows.first().onClick!!()

        // Assert
        val expected = McpRequest.Intent(
            id = "first",
            source = source,
            walletId = WALLET_ID,
        )
        verify(exactly = 1) { mcpRequestService.request(expected) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN first page fails WHEN loaded THEN error dialog is shown and closing it dismisses the sheet`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns IOException().left()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val message = slot<DialogMessage>()
        verify(exactly = 1) { messageSender.send(capture(message)) }
        assertThat(message.captured.title).isEqualTo(resourceReference(R.string.common_something_went_wrong))
        assertThat(message.captured.message).isEqualTo(resourceReference(R.string.common_try_again_later))
        verify(exactly = 0) { callback.onIntentsHistoryDismiss() }
        message.captured.onDismissRequest()
        verify(exactly = 1) { callback.onIntentsHistoryDismiss() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a page is shown WHEN the next one fails THEN the list stays and the sheet is not dismissed`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = 2).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) } returns IOException().left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        val ready = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
        (ready as McpIntentsHistoryUM.NextPage.Ready).onLoadMore()
        advanceUntilIdle()

        // Assert
        val message = slot<DialogMessage>()
        verify(exactly = 1) { messageSender.send(capture(message)) }
        message.captured.onDismissRequest()
        verify(exactly = 0) { callback.onIntentsHistoryDismiss() }
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        assertThat(content.groups.flatMap { it.rows }.map { it.key }).containsExactly("first")
        assertThat(content.nextPage).isInstanceOf(McpIntentsHistoryUM.NextPage.Error::class.java)
        coVerify(exactly = 1) { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN next page failed WHEN explicitly retried THEN the same page is loaded and appended`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = 2).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) } returnsMany listOf(
            IOException().left(),
            IOException().left(),
            page(items = listOf(intent("second")), nextPage = null).right(),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val ready = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
        (ready as McpIntentsHistoryUM.NextPage.Ready).onLoadMore()
        advanceUntilIdle()

        // Act
        repeat(times = 2) {
            val failed = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
            (failed as McpIntentsHistoryUM.NextPage.Error).onRetry()
            advanceUntilIdle()
        }

        // Assert
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        assertThat(content.groups.flatMap { it.rows }.map { it.key })
            .containsExactly("first", "second", "agentConnected").inOrder()
        assertThat(content.nextPage).isEqualTo(McpIntentsHistoryUM.NextPage.End)
        coVerify(exactly = 3) { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) }
        verify(exactly = 2) { messageSender.send(any<DialogMessage>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no intents WHEN loaded THEN empty state is shown`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = emptyList(), nextPage = null).right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.content).isEqualTo(McpIntentsHistoryUM.Content.Empty)
        model.onDestroy()
    }

    @Test
    fun `GIVEN empty filtered page WHEN next page fails THEN retry is offered`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = emptyList(), nextPage = 2).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) } returns IOException().left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        ((model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage as McpIntentsHistoryUM.NextPage.Ready)
            .onLoadMore()
        advanceUntilIdle()

        // Assert
        val content = model.uiState.value.content as McpIntentsHistoryUM.Content.Data
        assertThat(content.nextPage).isInstanceOf(McpIntentsHistoryUM.NextPage.Error::class.java)
        verify(exactly = 0) { callback.onIntentsHistoryDismiss() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN first page succeeds WHEN loaded THEN history screen opened is sent with the service total`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = 2, total = 7).right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analytics.send(McpIntentHistoryAnalyticsEvent.HistoryScreenOpened(AGENT_ANALYTICS_NAME, total = 7))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no intents WHEN loaded THEN history screen opened is sent with zero total`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = emptyList(), nextPage = null, total = 0).right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analytics.send(McpIntentHistoryAnalyticsEvent.HistoryScreenOpened(AGENT_ANALYTICS_NAME, total = 0))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN history shown WHEN next page loaded THEN history screen opened is not sent again`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = 2, total = 2).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) } returns
            page(items = listOf(intent("second")), nextPage = null, total = 2).right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        val ready = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
        (ready as McpIntentsHistoryUM.NextPage.Ready).onLoadMore()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analytics.send(any<McpIntentHistoryAnalyticsEvent.HistoryScreenOpened>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN first page fails WHEN loaded THEN history load failed is sent and screen opened is not`() = runTest {
        // Arrange
        val error = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR,
            message = null,
            errorBody = null,
        )
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns error.left()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analytics.send(McpIntentHistoryAnalyticsEvent.HistoryLoadFailed(errorCode = "500")) }
        verify(exactly = 0) { analytics.send(any<McpIntentHistoryAnalyticsEvent.HistoryScreenOpened>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN history shown WHEN next page fails THEN history load failed is sent`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = 2).right()
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 2) } returns IOException().left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        val ready = (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).nextPage
        (ready as McpIntentsHistoryUM.NextPage.Ready).onLoadMore()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analytics.send(McpIntentHistoryAnalyticsEvent.HistoryLoadFailed(errorCode = "unknown")) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN created intent row WHEN clicked THEN intent selected is sent with its type`(
        source: McpRequest.Intent.Source,
    ) = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first", source = source)), nextPage = null).right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).groups.first().rows.first().onClick!!()

        // Assert
        val expected = McpIntentHistoryAnalyticsEvent.IntentSelected(source, McpIntentStatus.Created)
        verify(exactly = 1) { analytics.send(expected) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN completed intent row WHEN clicked THEN intent selected is sent with completed status`() = runTest {
        // Arrange
        val source = McpRequest.Intent.Source.Transaction(McpRequest.Intent.Source.Transaction.Type.SEND)
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("done", source = source, status = McpIntentStatus.Completed)), nextPage = null)
                .right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value.content as McpIntentsHistoryUM.Content.Data).groups.first().rows.first().onClick!!()

        // Assert
        val expected = McpIntentHistoryAnalyticsEvent.IntentSelected(source, McpIntentStatus.Completed)
        verify(exactly = 1) { analytics.send(expected) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN history shown WHEN no row clicked THEN intent selected is not sent`() = runTest {
        // Arrange
        coEvery { getMcpIntentHistoryUseCase(WALLET_ID, SESSION_ID, 1) } returns
            page(items = listOf(intent("first")), nextPage = null).right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analytics.send(any<McpIntentHistoryAnalyticsEvent.IntentSelected>()) }
        model.onDestroy()
    }

    private fun provideTestModels() = listOf(
        McpRequest.Intent.Source.Express(McpRequest.Intent.Source.Express.Type.EXCHANGE),
        McpRequest.Intent.Source.Transaction(McpRequest.Intent.Source.Transaction.Type.SEND),
    )

    private fun createModel(testScope: TestScope) = McpIntentsHistoryModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        getMcpIntentHistoryUseCase = getMcpIntentHistoryUseCase,
        mcpRequestService = mcpRequestService,
        messageSender = messageSender,
        analytics = analytics,
        paramsContainer = MutableParamsContainer(
            McpIntentsHistoryComponent.Params(
                sessionId = SESSION_ID,
                walletId = WALLET_ID,
                agentName = "Claude",
                analyticsAgentName = AGENT_ANALYTICS_NAME,
                connectedAtMillis = CONNECTED_AT_MILLIS,
                callback = callback,
            ),
        ),
    )

    private fun page(items: List<McpIntentHistoryItem>, nextPage: Int?, total: Int = items.size) =
        McpIntentHistoryPage(items = items, nextPage = nextPage, total = total)

    private fun intent(
        id: String,
        source: McpRequest.Intent.Source = McpRequest.Intent.Source.Express(McpRequest.Intent.Source.Express.Type.EXCHANGE),
        status: McpIntentStatus = McpIntentStatus.Created,
    ) = McpIntentHistoryItem(
        intentId = id,
        source = source,
        status = status,
        sessionId = SESSION_ID,
        createdAtMillis = INTENT_AT_MILLIS,
    )

    private companion object {
        const val SESSION_ID = "session-id"
        const val AGENT_ANALYTICS_NAME = "claude.ai"
        const val INTENT_AT_MILLIS = 1_790_000_000_000L
        const val CONNECTED_AT_MILLIS = 1_780_000_000_000L
        val WALLET_ID = UserWalletId("aabbcc")
    }
}