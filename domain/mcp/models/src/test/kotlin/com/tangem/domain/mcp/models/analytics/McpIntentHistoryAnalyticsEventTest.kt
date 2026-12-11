package com.tangem.domain.mcp.models.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.mcp.models.McpIntentStatus
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class McpIntentHistoryAnalyticsEventTest {

    @Test
    fun `GIVEN agent and total WHEN history screen opened built THEN it carries both`() {
        // Act
        val event = McpIntentHistoryAnalyticsEvent.HistoryScreenOpened(agentName = "claude.ai", total = 7)

        // Assert
        assertThat(event.id).isEqualTo("[MCP Intent History] History Screen Opened")
        assertThat(event.params).isEqualTo(mapOf("Agent Name" to "claude.ai", "Total" to "7"))
    }

    @Test
    fun `GIVEN empty history WHEN history screen opened built THEN total is zero`() {
        // Act
        val event = McpIntentHistoryAnalyticsEvent.HistoryScreenOpened(agentName = "claude.ai", total = 0)

        // Assert
        assertThat(event.params).isEqualTo(mapOf("Agent Name" to "claude.ai", "Total" to "0"))
    }

    @Test
    fun `GIVEN error code WHEN history load failed built THEN error code is sent`() {
        // Act
        val event = McpIntentHistoryAnalyticsEvent.HistoryLoadFailed(errorCode = "500")

        // Assert
        assertThat(event.id).isEqualTo("[MCP Intent History] History Load Failed")
        assertThat(event.params).isEqualTo(mapOf("Error Code" to "500"))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IntentSelected {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN intent source and status WHEN intent selected built THEN type and status are sent`(
            model: IntentSelectedModel,
        ) {
            // Act
            val event = McpIntentHistoryAnalyticsEvent.IntentSelected(source = model.source, status = model.status)

            // Assert
            assertThat(event.id).isEqualTo("[MCP Intent History] Intent Selected")
            assertThat(event.params)
                .isEqualTo(mapOf("Intent Type" to model.expectedType, "Status" to model.expectedStatus))
        }

        private fun provideTestModels() = listOf(
            IntentSelectedModel(EXCHANGE, McpIntentStatus.Created, "exchange", "Created"),
            IntentSelectedModel(EXCHANGE, McpIntentStatus.Completed, "exchange", "Completed"),
            IntentSelectedModel(SEND, McpIntentStatus.Created, "send", "Created"),
            IntentSelectedModel(SEND, McpIntentStatus.Completed, "send", "Completed"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ButtonToTransactions {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN intent type WHEN to transactions button built THEN only the type is sent`(
            model: ButtonToTransactionsModel,
        ) {
            // Act
            val event = McpIntentHistoryAnalyticsEvent.ButtonToTransactions(type = model.type)

            // Assert
            assertThat(event.id).isEqualTo("[MCP Intent History] Button - To Transactions")
            assertThat(event.params).isEqualTo(mapOf("Intent Type" to model.expectedType))
        }

        private fun provideTestModels() = listOf(
            ButtonToTransactionsModel(McpIntentAnalyticsEvent.IntentType.Exchange, "exchange"),
            ButtonToTransactionsModel(McpIntentAnalyticsEvent.IntentType.Send, "send"),
        )
    }

    data class ButtonToTransactionsModel(
        val type: McpIntentAnalyticsEvent.IntentType,
        val expectedType: String,
    )

    data class IntentSelectedModel(
        val source: McpRequest.Intent.Source,
        val status: McpIntentStatus,
        val expectedType: String,
        val expectedStatus: String,
    )

    private companion object {
        val EXCHANGE = McpRequest.Intent.Source.Express(McpRequest.Intent.Source.Express.Type.EXCHANGE)
        val SEND = McpRequest.Intent.Source.Transaction(McpRequest.Intent.Source.Transaction.Type.SEND)
    }
}