package com.tangem.domain.mcp.models.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam.Key.ERROR_CODE
import com.tangem.domain.mcp.models.McpIntentStatus
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.mcp.models.analytics.McpIntentAnalyticsEvent.IntentType

private const val MCP_INTENT_HISTORY_CATEGORY = "MCP Intent History"

private const val AGENT_NAME = "Agent Name"
private const val TOTAL = "Total"
private const val INTENT_TYPE = "Intent Type"
private const val STATUS = "Status"

/** The list of intents an agent raised, as the owner browses it. */
sealed class McpIntentHistoryAnalyticsEvent(
    event: String,
    params: Map<String, String>,
) : AnalyticsEvent(MCP_INTENT_HISTORY_CATEGORY, event, params) {

    /** Sent once the service answered the first page; [total] is the service's count, not the rows shown. */
    class HistoryScreenOpened(agentName: String, total: Int) : McpIntentHistoryAnalyticsEvent(
        event = "History Screen Opened",
        params = mapOf(AGENT_NAME to agentName, TOTAL to total.toString()),
    )

    class HistoryLoadFailed(errorCode: String) : McpIntentHistoryAnalyticsEvent(
        event = "History Load Failed",
        params = mapOf(ERROR_CODE to errorCode),
    )

    class IntentSelected(source: McpRequest.Intent.Source, status: McpIntentStatus) : McpIntentHistoryAnalyticsEvent(
        event = "Intent Selected",
        params = mapOf(INTENT_TYPE to IntentType.of(source).value, STATUS to status.analyticsValue()),
    )

    /** Sent from the sheet of a finished intent opened from the history. */
    class ButtonToTransactions(type: IntentType) : McpIntentHistoryAnalyticsEvent(
        event = "Button - To Transactions",
        params = mapOf(INTENT_TYPE to type.value),
    )
}

private fun McpIntentStatus.analyticsValue(): String = when (this) {
    McpIntentStatus.Created -> "Created"
    McpIntentStatus.Completed -> "Completed"
}