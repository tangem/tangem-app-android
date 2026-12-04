package com.tangem.features.collectibles.impl.activitylog.details.model.converter

import androidx.compose.ui.graphics.vector.ImageVector
import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_28
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_28
import com.tangem.core.ui.res.generated.icons.ic_cards_star_28
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM.RowUM
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM.StatusUM
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.toImmutableList
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesActivityDetailsConverterTest {

    private val copiedAddresses = mutableListOf<String>()
    private val copiedTxIds = mutableListOf<String>()
    private val exploredEvents = mutableListOf<CollectibleActivityEvent>()
    private val assistanceEvents = mutableListOf<CollectibleActivityEvent>()

    private val converter = CollectiblesActivityDetailsConverter(
        onCopyAddress = { address -> copiedAddresses += address },
        onCopyTxId = { txId -> copiedTxIds += txId },
        onExploreClick = { event -> exploredEvents += event },
        onGetAssistanceClick = { event -> assistanceEvents += event },
        formatDateTime = { instant -> instant.toString() },
    )

    @BeforeEach
    fun setUp() {
        copiedAddresses.clear()
        copiedTxIds.clear()
        exploredEvents.clear()
        assistanceEvents.clear()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an event WHEN convert THEN the details match the event type`(model: DetailsModel) {
        // Act
        val actual = converter.convert(event = model.event, isBalanceHidden = false)

        // Assert
        assertThat(actual.withoutActions()).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN balance hidden WHEN convert THEN details are marked hidden`() {
        // Act
        val actual = converter.convert(event = createFundsAdded(), isBalanceHidden = true)

        // Assert
        assertThat(actual.isBalanceHidden).isTrue()
    }

    @Test
    fun `GIVEN an address row and the tx id row WHEN copy clicked THEN the address and the tx id are copied`() {
        // Arrange
        val rows = converter.convert(event = createFundsAdded(), isBalanceHidden = false).rows

        // Act
        rows.forEach { row -> row.onCopyClick?.invoke() }

        // Assert
        assertThat(copiedAddresses).containsExactly(ADDRESS)
        assertThat(copiedTxIds).containsExactly(TX_HASH)
    }

    @Test
    fun `GIVEN details WHEN the rows are clicked THEN only the tx id row opens the event in the explorer`() {
        // Arrange
        val event = createFundsAdded()
        val rows = converter.convert(event = event, isBalanceHidden = false).rows

        // Act
        rows.forEach { row -> row.onExploreClick?.invoke() }

        // Assert
        assertThat(rows.map { row -> row.onExploreClick != null }).containsExactly(false, true).inOrder()
        assertThat(exploredEvents).containsExactly(event)
    }

    @Test
    fun `GIVEN details WHEN get assistance clicked THEN the event is reported`() {
        // Arrange
        val event = createFundsAdded()
        val details = converter.convert(event = event, isBalanceHidden = false)

        // Act
        details.onGetAssistanceClick()

        // Assert
        assertThat(assistanceEvents).containsExactly(event)
    }

    private fun provideTestModels() = listOf(
        DetailsModel(
            event = createFundsAdded(),
            expected = expectedDetails(
                title = resourceReference(R.string.common_add_funds),
                icon = Icons.ic_arrow_down_28,
                headline = stringReference("+$500.00"),
                description = stringReference("+500.00${NBSP}USDC"),
                rows = listOf(row(R.string.common_from, BRIEF_ADDRESS)),
            ),
        ),
        DetailsModel(
            event = CollectibleActivityEvent.Withdrawn(
                id = "withdrawn",
                occurredAt = OCCURRED_AT,
                txId = TX_ID,
                txHash = TX_HASH,
                amount = BigDecimal("250"),
                toAddress = ADDRESS,
            ),
            expected = expectedDetails(
                title = resourceReference(R.string.common_withdrawal),
                icon = Icons.ic_arrow_up_28,
                headline = stringReference("−$250.00"),
                description = stringReference("−250.00${NBSP}USDC"),
                rows = listOf(row(R.string.common_to, BRIEF_ADDRESS)),
            ),
        ),
        DetailsModel(
            event = CollectibleActivityEvent.PackPurchased(
                id = "purchased",
                occurredAt = OCCURRED_AT,
                txId = TX_ID,
                txHash = TX_HASH,
                amount = BigDecimal("52"),
                machineName = MACHINE,
            ),
            expected = expectedDetails(
                title = resourceReference(R.string.collectibles_activity_log_purchase_pack),
                icon = Icons.ic_arrow_up_28,
                headline = stringReference("−$52.00"),
                description = stringReference("−52.00${NBSP}USDC"),
                rows = listOf(row(R.string.collectibles_activity_log_machine, MACHINE)),
            ),
        ),
        DetailsModel(
            event = CollectibleActivityEvent.PackRefunded(
                id = "refunded",
                occurredAt = OCCURRED_AT,
                txId = TX_ID,
                txHash = TX_HASH,
                amount = BigDecimal("50"),
                machineName = MACHINE,
            ),
            expected = expectedDetails(
                title = resourceReference(R.string.collectibles_activity_log_refunded_pack),
                icon = Icons.ic_arrow_down_28,
                headline = stringReference("+$50.00"),
                description = stringReference("+50.00${NBSP}USDC"),
                status = StatusUM.Refunded,
                rows = listOf(row(R.string.collectibles_activity_log_machine, MACHINE)),
            ),
        ),
        DetailsModel(
            event = CollectibleActivityEvent.InstantBuyback(
                id = "instant",
                occurredAt = OCCURRED_AT,
                txId = TX_ID,
                txHash = TX_HASH,
                amount = BigDecimal("23.52"),
                card = CARD,
            ),
            expected = expectedDetails(
                title = resourceReference(R.string.collectibles_machine_detail_instant_buyback),
                icon = Icons.ic_arrow_down_28,
                headline = stringReference("+$23.52"),
                description = stringReference("+23.52${NBSP}USDC"),
                rows = listOf(row(R.string.collectibles_card_details_title, CARD_TITLE)),
            ),
        ),
        DetailsModel(
            event = CollectibleActivityEvent.ManualBuyback(
                id = "manual",
                occurredAt = OCCURRED_AT,
                txId = TX_ID,
                txHash = TX_HASH,
                amount = BigDecimal("41.1"),
                card = CARD,
            ),
            expected = expectedDetails(
                title = resourceReference(R.string.collectibles_activity_log_manual_buyback),
                icon = Icons.ic_arrow_down_28,
                headline = stringReference("+$41.10"),
                description = stringReference("+41.10${NBSP}USDC"),
                rows = listOf(row(R.string.collectibles_card_details_title, CARD_TITLE)),
            ),
        ),
        DetailsModel(
            event = createNftReceived(insuredValue = BigDecimal("56.32")),
            expected = expectedDetails(
                title = resourceReference(R.string.collectibles_activity_log_received_nft),
                icon = Icons.ic_cards_star_28,
                headline = stringReference(CARD_TITLE),
                description = null,
                rows = listOf(row(R.string.collectibles_card_details_insured_value, "$56.32")),
            ),
        ),
        DetailsModel(
            event = createNftReceived(insuredValue = null),
            expected = expectedDetails(
                title = resourceReference(R.string.collectibles_activity_log_received_nft),
                icon = Icons.ic_cards_star_28,
                headline = stringReference(CARD_TITLE),
                description = null,
                rows = emptyList(),
            ),
        ),
    )

    data class DetailsModel(val event: CollectibleActivityEvent, val expected: CollectiblesActivityDetailsUM)

    @Suppress("LongParameterList")
    private fun expectedDetails(
        title: TextReference,
        icon: ImageVector,
        headline: TextReference,
        description: TextReference?,
        rows: List<RowUM>,
        status: StatusUM = StatusUM.Completed,
    ) = CollectiblesActivityDetailsUM(
        title = title,
        dateTime = stringReference(OCCURRED_AT.toString()),
        icon = icon,
        headline = headline,
        description = description,
        status = status,
        rows = (rows + row(R.string.common_transaction_id, BRIEF_TX_HASH)).toImmutableList(),
        isBalanceHidden = false,
        onGetAssistanceClick = NO_ACTION,
    )

    private fun row(title: Int, value: String) = RowUM(title = resourceReference(title), value = stringReference(value))

    private fun CollectiblesActivityDetailsUM.withoutActions() = copy(
        rows = rows.map { row -> row.copy(onCopyClick = null, onExploreClick = null) }.toImmutableList(),
        onGetAssistanceClick = NO_ACTION,
    )

    private fun createFundsAdded() = CollectibleActivityEvent.FundsAdded(
        id = "funds_added",
        occurredAt = OCCURRED_AT,
        txId = TX_ID,
        txHash = TX_HASH,
        amount = BigDecimal("500"),
        fromAddress = ADDRESS,
    )

    private fun createNftReceived(insuredValue: BigDecimal?) = CollectibleActivityEvent.NftReceived(
        id = "nft",
        occurredAt = OCCURRED_AT,
        txId = TX_ID,
        txHash = TX_HASH,
        card = CARD,
        insuredValue = insuredValue,
    )

    private companion object {
        val OCCURRED_AT: Instant = Instant.parse("2026-09-24T12:00:00Z")
        const val ADDRESS = "5QwXk9vJ3yHbZr7NmT2pLcE8dFgA4sU6hR1oWiBn32b8"
        const val BRIEF_ADDRESS = "5Qw...32b8"
        const val TX_ID = "tx"
        const val TX_HASH = "4vJ9JU1bJJE96FWSJKvHsmmFADCg4gpZQff4P3bkLKi1Q3t7p8sUoAZJm2dNJXuE5fyCo6QpZ3s6BYYgDxStRzYr"
        const val BRIEF_TX_HASH = "4vJ...RzYr"
        const val MACHINE = "Pokemon 150"
        val CARD = CollectibleActivityEvent.Card(year = "2000", serialNumber = "236", cardName = "Tom Brady")
        const val CARD_TITLE = "2000 #236 Tom Brady"
        val NO_ACTION: () -> Unit = {}

        /** The crypto format joins the amount and the symbol with a no-break space. */
        const val NBSP = "\u00A0"
    }
}