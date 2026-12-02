package com.tangem.data.collectibles.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.grow.datasource.collectibles.models.response.CollectiblesHistoryResponse.EventDTO
import com.tangem.grow.datasource.collectibles.models.response.CollectiblesHistoryResponse.EventTypeDTO
import com.tangem.grow.datasource.collectibles.models.response.model.MachineSummaryDTO
import com.tangem.grow.datasource.collectibles.models.response.model.CollectiblesNftDTO
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectibleHistoryEventConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a backend event WHEN converted THEN it is the expected activity event`(model: ConvertModel) {
        // Act
        val actual = CollectibleHistoryEventConverter.convert(model.dto)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.PACK_PURCHASED,
                txId = "spin",
                purchaseTxHash = "purchaseHash",
                machine = MACHINE,
                amount = BigDecimal("5100"),
            ),
            expected = CollectibleActivityEvent.PackPurchased(
                id = "pack-purchased:spin",
                occurredAt = OCCURRED_AT,
                txId = "spin",
                txHash = "purchaseHash",
                amount = BigDecimal("51.00"),
                machineName = "Elite Pokémon Gacha Pack",
            ),
        ),
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.REFUNDED,
                txId = "spin",
                refundedTxHash = "refundHash",
                machine = MACHINE,
                amount = BigDecimal("5000"),
            ),
            expected = CollectibleActivityEvent.PackRefunded(
                id = "refunded:spin",
                occurredAt = OCCURRED_AT,
                txId = "spin",
                txHash = "refundHash",
                amount = BigDecimal("50.00"),
                machineName = "Elite Pokémon Gacha Pack",
            ),
        ),
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.NFT_RECEIVED,
                txId = "spin",
                nftSentTxHash = "nftHash",
                card = CARD,
            ),
            expected = CollectibleActivityEvent.NftReceived(
                id = "nft-received:spin:nftAddress",
                occurredAt = OCCURRED_AT,
                txId = "spin",
                txHash = "nftHash",
                card = EXPECTED_CARD,
                insuredValue = BigDecimal("35.00"),
            ),
        ),
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.BUYBACK_INSTANT,
                buybackId = "buyback",
                buybackTxHash = "buybackHash",
                amount = BigDecimal("4250"),
                card = CARD,
            ),
            expected = CollectibleActivityEvent.InstantBuyback(
                id = "buyback-instant:buyback",
                occurredAt = OCCURRED_AT,
                txId = "buyback",
                txHash = "buybackHash",
                amount = BigDecimal("42.50"),
                card = EXPECTED_CARD,
            ),
        ),
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.BUYBACK_MANUAL,
                buybackId = "buyback",
                buybackTxHash = "buybackHash",
                amount = BigDecimal("4250"),
                card = CARD,
            ),
            expected = CollectibleActivityEvent.ManualBuyback(
                id = "buyback-manual:buyback",
                occurredAt = OCCURRED_AT,
                txId = "buyback",
                txHash = "buybackHash",
                amount = BigDecimal("42.50"),
                card = EXPECTED_CARD,
            ),
        ),
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.PACK_PURCHASED,
                txId = "spin",
                machine = MACHINE,
                amount = BigDecimal("5100"),
            ),
            expected = null,
        ),
        ConvertModel(dto = createDto(eventType = EventTypeDTO.UNKNOWN, txId = "spin"), expected = null),
        ConvertModel(
            dto = createDto(eventType = EventTypeDTO.NFT_RECEIVED, txId = "spin", nftSentTxHash = "nftHash"),
            expected = null,
        ),
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.PACK_PURCHASED,
                purchaseTxHash = "purchaseHash",
                machine = MACHINE,
                amount = BigDecimal("5100"),
            ),
            expected = null,
        ),
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.BUYBACK_INSTANT,
                buybackId = "buyback",
                buybackTxHash = "buybackHash",
                card = CARD,
            ),
            expected = null,
        ),
        ConvertModel(
            dto = createDto(
                eventType = EventTypeDTO.REFUNDED,
                txId = "spin",
                refundedTxHash = "refundHash",
                machine = MACHINE,
                amount = BigDecimal("5000"),
                eventDate = "yesterday",
            ),
            expected = null,
        ),
    )

    data class ConvertModel(val dto: EventDTO, val expected: CollectibleActivityEvent?)

    @Suppress("LongParameterList")
    private fun createDto(
        eventType: EventTypeDTO,
        eventDate: String = OCCURRED_AT.toString(),
        txId: String? = null,
        buybackId: String? = null,
        purchaseTxHash: String? = null,
        refundedTxHash: String? = null,
        buybackTxHash: String? = null,
        nftSentTxHash: String? = null,
        machine: MachineSummaryDTO? = null,
        amount: BigDecimal? = null,
        card: CollectiblesNftDTO? = null,
    ) = EventDTO(
        eventType = eventType,
        eventDate = eventDate,
        txId = txId,
        buybackId = buybackId,
        purchaseTxHash = purchaseTxHash,
        refundedTxHash = refundedTxHash,
        buybackTxHash = buybackTxHash,
        nftSentTxHash = nftSentTxHash,
        machine = machine,
        amount = amount,
        card = card,
    )

    private companion object {
        val OCCURRED_AT: Instant = Instant.parse("2026-08-25T08:21:07.518119Z")

        val MACHINE = MachineSummaryDTO(
            externalId = "pokemon_50",
            name = "Elite Pokémon Gacha Pack",
            shortName = "PKMN 50",
        )

        val CARD = CollectiblesNftDTO(
            nftAddress = "nftAddress",
            gradingCompany = "PSA",
            grade = "GEM-MT 10",
            gradeNum = "10",
            gradingId = "123979330",
            imageFront = null,
            imageBack = null,
            rarity = null,
            year = "2000",
            cardName = "Tom Brady",
            serialNumber = "236",
            insuredValue = BigDecimal("3500"),
        )

        val EXPECTED_CARD = CollectibleActivityEvent.Card(year = "2000", serialNumber = "236", cardName = "Tom Brady")
    }
}