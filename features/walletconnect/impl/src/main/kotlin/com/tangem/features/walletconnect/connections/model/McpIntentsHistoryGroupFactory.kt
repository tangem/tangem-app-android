package com.tangem.features.walletconnect.connections.model

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.domain.mcp.models.McpIntentHistoryItem
import com.tangem.domain.mcp.models.McpIntentStatus
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.features.walletconnect.connections.entity.McpIntentsHistoryUM
import com.tangem.features.walletconnect.impl.R
import kotlinx.collections.immutable.toImmutableList
import org.joda.time.DateTime
import org.joda.time.LocalDate

/** Lays the intents out by the day they were raised, the newest day first. */
internal class McpIntentsHistoryGroupFactory(private val today: () -> LocalDate = { LocalDate.now() }) {

    /**
     * @param agentConnectedAtMillis when the agent connected, shown as the last row; `null` while older intents
     * can still be loaded, as the connection is older than all of them.
     */
    fun create(
        items: List<McpIntentHistoryItem>,
        agentConnectedAtMillis: Long?,
        onIntentClick: (McpRequest.Intent) -> Unit,
    ): List<McpIntentsHistoryUM.DayGroup> {
        val rows = items.map { item ->
            item.createdAtMillis to McpIntentsHistoryUM.Row(
                key = item.intentId,
                kind = item.source.toKind(),
                time = formatTime(item.createdAtMillis),
                status = item.status.toUM(),
                onClick = { onIntentClick(McpRequest.Intent(id = item.intentId, source = item.source)) },
            )
        } + listOfNotNull(
            agentConnectedAtMillis?.let { millis ->
                millis to McpIntentsHistoryUM.Row(
                    key = AGENT_CONNECTED_KEY,
                    kind = McpIntentsHistoryUM.Kind.AgentConnected,
                    time = formatTime(millis),
                    status = null,
                    onClick = null,
                )
            },
        )

        return rows
            .groupBy { (millis, _) -> DateTime(millis).toLocalDate() }
            .map { (day, dayRows) ->
                McpIntentsHistoryUM.DayGroup(
                    key = day.toString(),
                    title = day.toTitle(),
                    rows = dayRows.map { (_, row) -> row }.toImmutableList(),
                )
            }
    }

    private fun LocalDate.toTitle(): TextReference {
        val now = today()

        return when (this) {
            now -> resourceReference(R.string.common_today)
            now.minusDays(1) -> resourceReference(R.string.mcp_intents_history_yesterday)
            else -> stringReference(
                DateTimeFormatters.formatDate(date = toDateTimeAtStartOfDay(), formatter = DateTimeFormatters.dateMMMd),
            )
        }
    }

    private fun formatTime(millis: Long): String =
        DateTimeFormatters.formatDate(date = DateTime(millis), formatter = DateTimeFormatters.timeFormatter)

    private fun McpRequest.Intent.Source.toKind() = when (this) {
        is McpRequest.Intent.Source.Express -> McpIntentsHistoryUM.Kind.Swap
        is McpRequest.Intent.Source.Transaction -> McpIntentsHistoryUM.Kind.Send
    }

    private fun McpIntentStatus.toUM() = when (this) {
        McpIntentStatus.Created -> McpIntentsHistoryUM.Status.New
        McpIntentStatus.Completed -> McpIntentsHistoryUM.Status.Viewed
    }

    private companion object {
        const val AGENT_CONNECTED_KEY = "agentConnected"
    }
}