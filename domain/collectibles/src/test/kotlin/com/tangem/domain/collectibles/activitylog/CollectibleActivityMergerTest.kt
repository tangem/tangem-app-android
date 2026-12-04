package com.tangem.domain.collectibles.activitylog

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectibleVaultTransfer
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

internal class CollectibleActivityMergerTest {

    @Test
    fun `GIVEN transfers alone WHEN merge THEN incoming ones are deposits and outgoing ones withdrawals`() {
        // Arrange
        val incoming = createTransfer(txHash = "in", isOutgoing = false, counterparty = "sender")
        val outgoing = createTransfer(txHash = "out", isOutgoing = true, counterparty = "recipient", minutesAgo = 5)

        // Act
        val actual = mergeCollectibleActivity(transfers = listOf(incoming, outgoing), historyEvents = emptyList())

        // Assert
        assertThat(actual).containsExactly(
            CollectibleActivityEvent.FundsAdded(
                id = "in",
                occurredAt = incoming.occurredAt,
                txId = "in",
                txHash = "in",
                amount = incoming.amount,
                fromAddress = "sender",
            ),
            CollectibleActivityEvent.Withdrawn(
                id = "out",
                occurredAt = outgoing.occurredAt,
                txId = "out",
                txHash = "out",
                amount = outgoing.amount,
                toAddress = "recipient",
            ),
        ).inOrder()
    }

    @Test
    fun `GIVEN a backend event of a transfer WHEN merge THEN the event takes the transfer's place`() {
        // Arrange
        val purchaseTransfer = createTransfer(txHash = "purchase", isOutgoing = true)
        val purchase = CollectibleActivityEvent.PackPurchased(
            id = "tx-uuid",
            occurredAt = purchaseTransfer.occurredAt,
            txId = "purchase",
            txHash = "purchase",
            amount = BigDecimal("51"),
            machineName = "Pokemon 50",
        )

        // Act
        val actual = mergeCollectibleActivity(transfers = listOf(purchaseTransfer), historyEvents = listOf(purchase))

        // Assert
        assertThat(actual).containsExactly(purchase)
    }

    @Test
    fun `GIVEN hashes differing only in case WHEN merge THEN they are different transactions`() {
        // Arrange
        val transfer = createTransfer(txHash = "AbC", isOutgoing = true)
        val purchase = CollectibleActivityEvent.PackPurchased(
            id = "tx-uuid",
            occurredAt = transfer.occurredAt,
            txId = "abc",
            txHash = "abc",
            amount = BigDecimal("51"),
            machineName = "Pokemon 50",
        )

        // Act
        val actual = mergeCollectibleActivity(transfers = listOf(transfer), historyEvents = listOf(purchase))

        // Assert
        assertThat(actual.map(CollectibleActivityEvent::txId)).containsExactly("abc", "AbC")
    }

    @Test
    fun `GIVEN events of both sources WHEN merge THEN they go newest first`() {
        // Arrange
        val older = createTransfer(txHash = "older", minutesAgo = 30)
        val newer = createTransfer(txHash = "newer", minutesAgo = 10)
        val nft = CollectibleActivityEvent.NftReceived(
            id = "nft",
            occurredAt = NOW.minus(Duration.ofMinutes(20)),
            txId = "nft-tx",
            txHash = "nft-tx",
            card = CollectibleActivityEvent.Card(year = "2024", serialNumber = "1", cardName = "Pikachu"),
            insuredValue = null,
        )

        // Act
        val actual = mergeCollectibleActivity(transfers = listOf(older, newer), historyEvents = listOf(nft))

        // Assert
        assertThat(actual.map(CollectibleActivityEvent::id)).containsExactly("newer", "nft", "older").inOrder()
    }

    private fun createTransfer(
        txHash: String,
        isOutgoing: Boolean = false,
        counterparty: String = "counterparty",
        minutesAgo: Long = 0,
    ) = CollectibleVaultTransfer(
        txHash = txHash,
        occurredAt = NOW.minus(Duration.ofMinutes(minutesAgo)),
        isOutgoing = isOutgoing,
        amount = BigDecimal("10"),
        counterpartyAddress = counterparty,
    )

    private companion object {
        val NOW: Instant = Instant.parse("2026-11-26T12:00:00Z")
    }
}