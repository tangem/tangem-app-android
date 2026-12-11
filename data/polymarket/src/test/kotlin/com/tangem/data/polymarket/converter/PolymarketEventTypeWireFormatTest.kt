package com.tangem.data.polymarket.converter

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.grow.datasource.polymarket.models.PolymarketActivityDto
import com.tangem.grow.datasource.polymarket.models.PolymarketOpenPositionDto
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketEventTypeWireFormatTest {

    private val moshi = Moshi.Builder().build()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN optional eventType on the wire WHEN decoded and mapped THEN raw value is preserved or null when blank`(
        model: DecodeModel,
    ) {
        // Arrange
        val json = model.entity.json(model.field)

        // Act
        val eventType = when (model.entity) {
            Entity.OpenPosition -> PolymarketOpenPositionConverter.convert(
                requireNotNull(moshi.adapter(PolymarketOpenPositionDto::class.java).fromJson(json)),
            ).eventType
            Entity.ActivityEvent -> PolymarketActivityConverter.convert(
                requireNotNull(moshi.adapter(PolymarketActivityDto::class.java).fromJson(json)),
            ).market?.event?.eventType
        }

        // Assert
        assertThat(eventType).isEqualTo(model.expected)
    }

    private fun provideTestModels(): List<DecodeModel> = Entity.entries.flatMap { entity ->
        listOf(
            DecodeModel(entity, field = "", expected = null),
            DecodeModel(entity, field = "\"eventType\":null,", expected = null),
            DecodeModel(entity, field = "\"eventType\":\"\",", expected = null),
            DecodeModel(entity, field = "\"eventType\":\"   \",", expected = null),
            DecodeModel(entity, field = "\"eventType\":\"politics\",", expected = "politics"),
            DecodeModel(entity, field = "\"eventType\":\"crypto_up_down\",", expected = "crypto_up_down"),
        )
    }

    internal data class DecodeModel(val entity: Entity, val field: String, val expected: String?)

    internal enum class Entity {
        OpenPosition {
            override fun json(field: String) = """{
                $field
                "conditionId":"condition","assetId":"asset","title":"Market","outcome":"Yes",
                "size":"1","avgPrice":"0.5","curPrice":"0.6","initialValue":"0.5",
                "currentValue":"0.6","cashPnl":"0.1","percentPnl":"20","realizedPnl":"0",
                "totalBought":"1","redeemable":false,"negRisk":false,"acceptingOrders":true,
                "live":false,"resolutionStatus":"OPEN"
            }""".trimIndent()
        },
        ActivityEvent {
            override fun json(field: String) = """{
                "id":"act-1","type":"BUY","occurredAt":"2026-10-22T12:00:00Z","amount":"10",
                "market":{
                    "conditionId":"condition","outcomeIndex":0,"shares":"10",
                    "event":{
                        $field
                        "eventId":"event-1","slug":"event-slug","title":"Event"
                    }
                }
            }""".trimIndent()
        },
        ;

        abstract fun json(field: String): String
    }
}