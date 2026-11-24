package com.tangem.features.walletconnect.connections.model

import android.text.format.DateFormat
import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.mcp.models.McpIntentHistoryItem
import com.tangem.domain.mcp.models.McpIntentStatus
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.features.walletconnect.connections.entity.McpIntentsHistoryUM
import com.tangem.features.walletconnect.impl.R
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.joda.time.DateTime
import org.joda.time.LocalDate
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class McpIntentsHistoryGroupFactoryTest {

    private val factory = McpIntentsHistoryGroupFactory(today = { TODAY })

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

    @Test
    fun `GIVEN intents of three days WHEN create THEN groups are titled today yesterday and by date`() {
        // Arrange
        val items = listOf(
            swap(id = "today", at = TODAY.at(hour = 16)),
            swap(id = "yesterday", at = TODAY.minusDays(1).at(hour = 9)),
            swap(id = "older", at = TODAY.minusDays(40).at(hour = 9)),
        )

        // Act
        val actual = factory.create(items = items, agentConnectedAtMillis = null, onIntentClick = {})

        // Assert
        assertThat(actual.map { it.rows.map(McpIntentsHistoryUM.Row::key) })
            .containsExactly(listOf("today"), listOf("yesterday"), listOf("older")).inOrder()
        assertThat(actual[0].title).isEqualTo(resourceReference(R.string.common_today))
        assertThat(actual[1].title).isEqualTo(resourceReference(R.string.mcp_intents_history_yesterday))
        assertThat(actual[2].title).isNotEqualTo(resourceReference(R.string.common_today))
    }

    @Test
    fun `GIVEN matching dates in different years WHEN create THEN groups have distinct stable keys`() {
        // Arrange
        val day = TODAY.minusDays(40)
        val items = listOf(
            swap(id = "recent", at = day.at(hour = 12)),
            swap(id = "older", at = day.minusYears(1).at(hour = 12)),
        )

        // Act
        val actual = factory.create(items = items, agentConnectedAtMillis = null, onIntentClick = {})

        // Assert
        assertThat(actual[0].title).isEqualTo(actual[1].title)
        assertThat(actual.map { it.key }).containsExactly(day.toString(), day.minusYears(1).toString()).inOrder()
    }

    @Test
    fun `GIVEN intents of one day WHEN create THEN they share a group in the given order`() {
        // Arrange
        val items = listOf(
            swap(id = "late", at = TODAY.at(hour = 18)),
            swap(id = "early", at = TODAY.at(hour = 8)),
        )

        // Act
        val actual = factory.create(items = items, agentConnectedAtMillis = null, onIntentClick = {})

        // Assert
        assertThat(actual).hasSize(1)
        assertThat(actual.single().rows.map { it.key }).containsExactly("late", "early").inOrder()
    }

    @Test
    fun `GIVEN source and status WHEN create THEN row kind and status follow them`() {
        // Arrange
        val items = listOf(
            swap(id = "new-swap", at = TODAY.at(hour = 12)),
            send(id = "viewed-send", at = TODAY.at(hour = 11), status = McpIntentStatus.Completed),
        )

        // Act
        val rows = factory.create(items = items, agentConnectedAtMillis = null, onIntentClick = {}).single().rows

        // Assert
        assertThat(rows.map { it.kind })
            .containsExactly(McpIntentsHistoryUM.Kind.Swap, McpIntentsHistoryUM.Kind.Send).inOrder()
        assertThat(rows.map { it.status })
            .containsExactly(McpIntentsHistoryUM.Status.New, McpIntentsHistoryUM.Status.Viewed).inOrder()
    }

    @Test
    fun `GIVEN connection time WHEN create THEN agent connected row closes the list without status or click`() {
        // Arrange
        val items = listOf(swap(id = "intent", at = TODAY.at(hour = 12)))
        val connectedAt = TODAY.minusDays(1).at(hour = 15)

        // Act
        val actual = factory.create(items = items, agentConnectedAtMillis = connectedAt, onIntentClick = {})

        // Assert
        val last = actual.last().rows.last()
        assertThat(last.kind).isEqualTo(McpIntentsHistoryUM.Kind.AgentConnected)
        assertThat(last.status).isNull()
        assertThat(last.onClick).isNull()
    }

    @Test
    fun `GIVEN intent row WHEN clicked THEN its intent is passed on`() {
        // Arrange
        val onIntentClick: (McpRequest.Intent) -> Unit = mockk(relaxed = true)
        val items = listOf(send(id = "intent", at = TODAY.at(hour = 12)))
        val row = factory.create(items = items, agentConnectedAtMillis = null, onIntentClick = onIntentClick)
            .single().rows.single()

        // Act
        row.onClick!!()

        // Assert
        val expected = McpRequest.Intent(
            id = "intent",
            source = McpRequest.Intent.Source.Transaction(McpRequest.Intent.Source.Transaction.Type.SEND),
        )
        verify(exactly = 1) { onIntentClick(expected) }
    }

    private fun LocalDate.at(hour: Int): Long = toDateTime(org.joda.time.LocalTime(hour, 0)).millis

    private fun swap(id: String, at: Long, status: McpIntentStatus = McpIntentStatus.Created) =
        McpIntentHistoryItem(
            intentId = id,
            source = McpRequest.Intent.Source.Express(McpRequest.Intent.Source.Express.Type.EXCHANGE),
            status = status,
            sessionId = "session",
            createdAtMillis = at,
        )

    private fun send(id: String, at: Long, status: McpIntentStatus = McpIntentStatus.Created) =
        McpIntentHistoryItem(
            intentId = id,
            source = McpRequest.Intent.Source.Transaction(McpRequest.Intent.Source.Transaction.Type.SEND),
            status = status,
            sessionId = "session",
            createdAtMillis = at,
        )

    private companion object {
        val TODAY = LocalDate(2026, 11, 12)
    }
}