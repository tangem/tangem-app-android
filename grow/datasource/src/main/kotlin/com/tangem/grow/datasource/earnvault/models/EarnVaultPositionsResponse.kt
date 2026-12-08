package com.tangem.grow.datasource.earnvault.models

import com.tangem.core.remote.json.SkipMalformedElementsSerializer
import com.tangem.utils.logging.TangemLogger
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder

/**
 * [unavailable] are markets the backend could not compute and has no last known position for: the address may hold
 * one there.
 */
@Serializable
data class EarnVaultPositionsResponse(
    @SerialName("items")
    val items: List<EarnVaultPositionEntryDto>,
    @SerialName("unavailable")
    val unavailable: @Serializable(with = SkipMalformedElementsSerializer::class) List<EarnVaultUnavailableMarketDto> =
        emptyList(),
)

/** A position that does not decode still names its market when it can: the address may hold one there */
@Serializable(with = EarnVaultPositionEntrySerializer::class)
sealed interface EarnVaultPositionEntryDto {

    data class Readable(val position: EarnVaultPositionDto) : EarnVaultPositionEntryDto

    data class Malformed(val market: EarnVaultUnavailableMarketDto?) : EarnVaultPositionEntryDto
}

internal object EarnVaultPositionEntrySerializer : KSerializer<EarnVaultPositionEntryDto> {

    override val descriptor: SerialDescriptor = EarnVaultPositionDto.serializer().descriptor

    override fun deserialize(decoder: Decoder): EarnVaultPositionEntryDto {
        val jsonDecoder = decoder as? JsonDecoder
            ?: return EarnVaultPositionEntryDto.Readable(EarnVaultPositionDto.serializer().deserialize(decoder))
        val element = jsonDecoder.decodeJsonElement()
        val json = jsonDecoder.json

        return try {
            EarnVaultPositionEntryDto.Readable(json.decodeFromJsonElement(EarnVaultPositionDto.serializer(), element))
        } catch (e: IllegalArgumentException) {
            TangemLogger.e("Earn vault position is malformed", e)
            val market = try {
                json.decodeFromJsonElement(EarnVaultUnavailableMarketDto.serializer(), element)
            } catch (_: IllegalArgumentException) {
                null
            }
            EarnVaultPositionEntryDto.Malformed(market)
        }
    }

    override fun serialize(encoder: Encoder, value: EarnVaultPositionEntryDto) {
        when (value) {
            is EarnVaultPositionEntryDto.Readable ->
                EarnVaultPositionDto.serializer().serialize(encoder, value.position)
            is EarnVaultPositionEntryDto.Malformed ->
                throw SerializationException("A malformed Earn vault position is never encoded")
        }
    }
}

/**
 * [wrappedOwed] is the wrapped token vault flows left in the wallet, capped at its balance.
 * [isStale]: every figure but [earned] is the last known. [isEarnedStale]: [earned] is the last known; always true with
 * [isStale].
 */
@Serializable
data class EarnVaultPositionDto(
    @SerialName("vaultId")
    val vaultId: String,
    @SerialName("network")
    val network: String,
    @SerialName("balance")
    val balance: EarnVaultMoneyDto,
    @SerialName("pendingWithdraw")
    val pendingWithdraw: EarnVaultMoneyDto,
    @SerialName("earned")
    val earned: EarnVaultMoneyDto,
    @SerialName("wrappedOwed")
    val wrappedOwed: EarnVaultMoneyDto,
    @SerialName("unitsLockedUntil")
    val unitsLockedUntil: String?,
    @SerialName("asOf")
    val asOf: String,
    @SerialName("stale")
    val isStale: Boolean,
    @SerialName("earnedStale")
    val isEarnedStale: Boolean = false,
)

@Serializable
data class EarnVaultUnavailableMarketDto(
    @SerialName("vaultId")
    val vaultId: String,
    @SerialName("network")
    val network: String,
)

@Serializable
data class EarnVaultMoneyDto(
    @SerialName("amount")
    val amount: String,
    @SerialName("usd")
    val usd: String,
)