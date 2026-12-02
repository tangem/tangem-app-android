package com.tangem.data.collectibles.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.data.collectibles.store.CollectiblesActivityLogDTO.EventDTO
import com.tangem.data.collectibles.store.CollectiblesActivityLogDTO.Type
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectibleActivityEventConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an event WHEN stored and read back THEN it is the same event`(event: CollectibleActivityEvent) {
        // Act
        val actual = CollectibleActivityEventConverter.convert(CollectibleActivityEventDTOConverter.convert(event))

        // Assert
        assertThat(actual).isEqualTo(event)
    }

    @Test
    fun `GIVEN a record without what its type needs WHEN read THEN it is dropped`() {
        // Arrange
        val dto = EventDTO(
            type = Type.FUNDS_ADDED,
            id = "id",
            occurredAt = OCCURRED_AT.toString(),
            txId = "tx",
            txHash = "hash",
        )

        // Act
        val actual = CollectibleActivityEventConverter.convert(dto)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN a record with a broken date WHEN read THEN it is dropped`() {
        // Arrange
        val dto = EventDTO(
            type = Type.FUNDS_ADDED,
            id = "id",
            occurredAt = "yesterday",
            txId = "tx",
            txHash = "hash",
            amount = "10",
            address = "sender",
        )

        // Act
        val actual = CollectibleActivityEventConverter.convert(dto)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels(): List<CollectibleActivityEvent> = listOf(
        CollectibleActivityEvent.FundsAdded(
            id = "funds",
            occurredAt = OCCURRED_AT,
            txId = "tx1",
            txHash = "hash1",
            amount = BigDecimal("500.25"),
            fromAddress = "sender",
        ),
        CollectibleActivityEvent.Withdrawn(
            id = "withdrawn",
            occurredAt = OCCURRED_AT,
            txId = "tx2",
            txHash = "hash2",
            amount = BigDecimal("250"),
            toAddress = "recipient",
        ),
        CollectibleActivityEvent.PackPurchased(
            id = "purchased",
            occurredAt = OCCURRED_AT,
            txId = "tx3",
            txHash = "hash3",
            amount = BigDecimal("52"),
            machineName = "Pokemon 150",
        ),
        CollectibleActivityEvent.PackRefunded(
            id = "refunded",
            occurredAt = OCCURRED_AT,
            txId = "tx4",
            txHash = "hash4",
            amount = BigDecimal("50"),
            machineName = "Pokemon 150",
        ),
        CollectibleActivityEvent.InstantBuyback(
            id = "instant",
            occurredAt = OCCURRED_AT,
            txId = "tx5",
            txHash = "hash5",
            amount = BigDecimal("23.52"),
            card = CARD,
        ),
        CollectibleActivityEvent.ManualBuyback(
            id = "manual",
            occurredAt = OCCURRED_AT,
            txId = "tx6",
            txHash = "hash6",
            amount = BigDecimal("41.10"),
            card = CARD,
        ),
        CollectibleActivityEvent.NftReceived(
            id = "nft",
            occurredAt = OCCURRED_AT,
            txId = "tx7",
            txHash = "hash7",
            card = CollectibleActivityEvent.Card(year = null, serialNumber = null, cardName = "Pikachu"),
            insuredValue = BigDecimal("48"),
        ),
        CollectibleActivityEvent.NftReceived(
            id = "nft_uninsured",
            occurredAt = OCCURRED_AT,
            txId = "tx8",
            txHash = "hash8",
            card = CARD,
            insuredValue = null,
        ),
    )

    private companion object {
        val OCCURRED_AT: Instant = Instant.parse("2026-11-26T12:34:56.789Z")
        val CARD = CollectibleActivityEvent.Card(year = "2024", serialNumber = "200", cardName = "Series Ore")
    }
}