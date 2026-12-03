package com.tangem.features.collectibles.impl.activitylog.model.converter

import androidx.compose.ui.graphics.vector.ImageVector
import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.transactionrow.TangemTransactionRow
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_20
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.core.ui.res.generated.icons.ic_cards_star_20
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ActivityItemUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesActivityItemsConverterTest {

    private val clickedEvents = mutableListOf<CollectibleActivityEvent>()

    private val converter = CollectiblesActivityItemsConverter(
        onEventClick = { event -> clickedEvents += event },
        formatDay = { instant -> instant.atZone(ZoneId.systemDefault()).toLocalDate().toString() },
    )

    @BeforeEach
    fun setUp() {
        clickedEvents.clear()
    }

    @Test
    fun `GIVEN no events WHEN convert THEN list is empty`() {
        // Act
        val actual = converter.convert(emptyList())

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN events of three days WHEN convert THEN days go newest first with a gap before every day but the first`() {
        // Arrange
        val older = createFundsAdded(id = "older", occurredAt = NOW.minus(Duration.ofDays(3)))
        val today = createFundsAdded(id = "today", occurredAt = NOW)
        val yesterday = createFundsAdded(id = "yesterday", occurredAt = NOW.minus(Duration.ofDays(1)))

        // Act
        val actual = converter.convert(listOf(older, today, yesterday))

        // Assert
        assertThat(actual.map(ActivityItemUM::key)).containsExactly(
            "day:2026-11-26",
            "today",
            "gap:2026-11-25",
            "day:2026-11-25",
            "yesterday",
            "gap:2026-11-23",
            "day:2026-11-23",
            "older",
        ).inOrder()
    }

    @Test
    fun `GIVEN events of two days WHEN convert THEN each day is titled by the day formatter`() {
        // Arrange
        val events = listOf(
            createFundsAdded(id = "today", occurredAt = NOW),
            createFundsAdded(id = "earlier", occurredAt = NOW.minus(Duration.ofDays(2))),
        )

        // Act
        val actual = converter.convert(events).filterIsInstance<ActivityItemUM.DayHeader>()

        // Assert
        assertThat(actual).containsExactly(
            ActivityItemUM.DayHeader(key = "day:2026-11-26", title = stringReference("2026-11-26")),
            ActivityItemUM.DayHeader(key = "day:2026-11-24", title = stringReference("2026-11-24")),
        ).inOrder()
    }

    @Test
    fun `GIVEN events of one day out of order WHEN convert THEN they follow newest first under one header`() {
        // Arrange
        val morning = createFundsAdded(id = "morning", occurredAt = NOW.minus(Duration.ofHours(3)))
        val noon = createFundsAdded(id = "noon", occurredAt = NOW)

        // Act
        val actual = converter.convert(listOf(morning, noon))

        // Assert
        assertThat(actual.map(ActivityItemUM::key)).containsExactly("day:2026-11-26", "noon", "morning").inOrder()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an event WHEN convert THEN its row matches the event type`(model: RowModel) {
        // Act
        val actual = converter.convert(listOf(model.event))
            .filterIsInstance<ActivityItemUM.Event>()
            .single()
            .row as TangemTransactionRow.State.Content

        // Assert
        assertThat(actual.copy(onClick = null)).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN an event row WHEN clicked THEN the event is reported`() {
        // Arrange
        val event = createFundsAdded(id = "clicked", occurredAt = NOW)
        val row = converter.convert(listOf(event))
            .filterIsInstance<ActivityItemUM.Event>()
            .single()
            .row as TangemTransactionRow.State.Content

        // Act
        row.onClick?.invoke()

        // Assert
        assertThat(clickedEvents).containsExactly(event)
    }

    private fun provideTestModels() = listOf(
        RowModel(
            event = createFundsAdded(id = "funds_added", occurredAt = NOW),
            expected = expectedRow(
                id = "funds_added",
                icon = Icons.ic_arrow_down_20,
                title = resourceReference(R.string.common_add_funds),
                subtitle = addressSubtitle(R.string.transaction_history_from_inline_address),
                amount = stringReference("+$500.00"),
            ),
        ),
        RowModel(
            event = CollectibleActivityEvent.Withdrawn(
                id = "withdrawn",
                occurredAt = NOW,
                txId = TX_ID,
                txHash = TX_ID,
                amount = BigDecimal("250"),
                toAddress = ADDRESS,
            ),
            expected = expectedRow(
                id = "withdrawn",
                icon = Icons.ic_arrow_up_20,
                title = resourceReference(R.string.common_withdrawal),
                subtitle = addressSubtitle(R.string.transaction_history_to_inline_address),
                amount = stringReference("−$250.00"),
            ),
        ),
        RowModel(
            event = CollectibleActivityEvent.PackPurchased(
                id = "purchased",
                occurredAt = NOW,
                txId = TX_ID,
                txHash = TX_ID,
                amount = BigDecimal("52"),
                machineName = MACHINE,
            ),
            expected = expectedRow(
                id = "purchased",
                icon = Icons.ic_arrow_up_20,
                title = resourceReference(R.string.collectibles_activity_log_purchase_pack),
                subtitle = TangemTransactionRow.Subtitle.Text(label = stringReference(MACHINE)),
                amount = stringReference("−$52.00"),
            ),
        ),
        RowModel(
            event = CollectibleActivityEvent.PackRefunded(
                id = "refunded",
                occurredAt = NOW,
                txId = TX_ID,
                txHash = TX_ID,
                amount = BigDecimal("50"),
                machineName = MACHINE,
            ),
            expected = expectedRow(
                id = "refunded",
                icon = Icons.ic_arrow_down_20,
                title = resourceReference(R.string.collectibles_activity_log_refunded_pack),
                subtitle = TangemTransactionRow.Subtitle.Text(
                    label = resourceReference(R.string.collectibles_activity_log_refund_subtitle),
                ),
                amount = stringReference("+$50.00"),
            ),
        ),
        RowModel(
            event = CollectibleActivityEvent.InstantBuyback(
                id = "instant",
                occurredAt = NOW,
                txId = TX_ID,
                txHash = TX_ID,
                amount = BigDecimal("23.52"),
                card = CARD,
            ),
            expected = expectedRow(
                id = "instant",
                icon = Icons.ic_arrow_down_20,
                title = resourceReference(R.string.collectibles_machine_detail_instant_buyback),
                subtitle = TangemTransactionRow.Subtitle.Text(label = stringReference(CARD_TITLE)),
                amount = stringReference("+$23.52"),
            ),
        ),
        RowModel(
            event = CollectibleActivityEvent.ManualBuyback(
                id = "manual",
                occurredAt = NOW,
                txId = TX_ID,
                txHash = TX_ID,
                amount = BigDecimal("41.1"),
                card = CARD,
            ),
            expected = expectedRow(
                id = "manual",
                icon = Icons.ic_arrow_down_20,
                title = resourceReference(R.string.collectibles_activity_log_manual_buyback),
                subtitle = TangemTransactionRow.Subtitle.Text(label = stringReference(CARD_TITLE)),
                amount = stringReference("+$41.10"),
            ),
        ),
        RowModel(
            event = CollectibleActivityEvent.NftReceived(
                id = "nft",
                occurredAt = NOW,
                txId = TX_ID,
                txHash = TX_ID,
                card = CARD,
                insuredValue = BigDecimal("48"),
            ),
            expected = expectedRow(
                id = "nft",
                icon = Icons.ic_cards_star_20,
                title = resourceReference(R.string.collectibles_activity_log_received_nft),
                subtitle = TangemTransactionRow.Subtitle.Text(label = stringReference(CARD_TITLE)),
                amount = null,
            ),
        ),
    )

    data class RowModel(
        val event: CollectibleActivityEvent,
        val expected: TangemTransactionRow.State.Content,
    )

    private fun expectedRow(
        id: String,
        icon: ImageVector,
        title: TextReference,
        subtitle: TangemTransactionRow.Subtitle,
        amount: TextReference?,
    ) = TangemTransactionRow.State.Content(
        id = id,
        icon = icon,
        title = title,
        status = TangemTransactionRow.Status.Finished,
        subtitle = subtitle,
        amount = amount,
    )

    private fun addressSubtitle(template: Int) = TangemTransactionRow.Subtitle.Entity(
        template = resourceReference(id = template, formatArgs = wrappedList(BRIEF_ADDRESS)),
        avatar = TangemAvatar.UiState.Address(address = ADDRESS),
        address = BRIEF_ADDRESS,
    )

    private fun createFundsAdded(
        id: String = "funds_added",
        occurredAt: Instant = NOW,
        amount: BigDecimal = BigDecimal("500"),
        fromAddress: String = ADDRESS,
    ) = CollectibleActivityEvent.FundsAdded(
        id = id,
        occurredAt = occurredAt,
        txId = TX_ID,
        txHash = TX_ID,
        amount = amount,
        fromAddress = fromAddress,
    )

    private companion object {
        /** Noon in the device's zone, so a day either way never crosses into another date. */
        val NOW: Instant = ZonedDateTime.of(2026, 11, 26, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant()
        const val ADDRESS = "5QwXk9vJ3yHbZr7NmT2pLcE8dFgA4sU6hR1oWiBn32b8"
        const val BRIEF_ADDRESS = "5Qw...32b8"
        const val TX_ID = "tx"
        const val MACHINE = "Pokemon 150"
        val CARD = CollectibleActivityEvent.Card(year = "2024", serialNumber = "200", cardName = "Series Ore")
        const val CARD_TITLE = "2024 #200 Series Ore"
    }
}