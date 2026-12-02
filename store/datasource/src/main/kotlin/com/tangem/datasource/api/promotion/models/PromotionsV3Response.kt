package com.tangem.datasource.api.promotion.models

import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import com.tangem.core.remote.json.FallbackEnumSerializer
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PromotionsV3Response(
    @Json(name = "promotions") val promotions: List<PromotionDto>,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class PromotionDto(
        @Json(name = "id") val id: Int?,
        @Json(name = "name") val name: String,
        @SerialName("alreadyEnrolled") @Json(name = "alreadyEnrolled") val isAlreadyEnrolled: Boolean,
        @Json(name = "properties") val properties: Properties,
        @Json(name = "content") val content: Content,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Properties(
        @SerialName("payoutNeeded") @Json(name = "payoutNeeded") val isPayoutNeeded: Boolean,
        @Json(name = "payoutTokens") val payoutTokens: List<PayoutToken>?,
        @Json(name = "matchMode") val matchMode: MatchMode,
    )

    /** [tokenId], [tokenName], [tokenSymbol] and [decimals] are resolved by the backend from `/v1/coins`. */
    @Serializable
    @JsonClass(generateAdapter = true)
    data class PayoutToken(
        @Json(name = "tokenAddress") val tokenAddress: String,
        @Json(name = "networkId") val networkId: String,
        @Json(name = "tokenId") val tokenId: String?,
        @Json(name = "tokenName") val tokenName: String?,
        @Json(name = "tokenSymbol") val tokenSymbol: String?,
        @Json(name = "decimals") val decimals: Int?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Content(
        @Json(name = "campaignName") val campaignName: String,
        @Json(name = "campaignDescription") val campaignDescription: String?,
        @Json(name = "publicDescription") val publicDescription: List<DescriptionBlock>,
        @Json(name = "publicImage") val publicImage: String,
        @Json(name = "tncLink") val tncLink: Link,
        @Json(name = "actionButtonName") val actionButtonName: String,
        @Json(name = "payoutButtonName") val payoutButtonName: String?,
        @Json(name = "payoutAccountTitle") val payoutAccountTitle: String?,
    )

    /** One flat shape for every block [type], so a type unknown to this app version parses as [BlockType.UNKNOWN]. */
    @Serializable
    @JsonClass(generateAdapter = true)
    data class DescriptionBlock(
        @Json(name = "type") val type: BlockType,
        @Json(name = "title") val title: String?,
        @Json(name = "text") val text: String?,
        @Json(name = "items") val items: List<BlockItem>?,
        @Json(name = "headers") val headers: List<String>?,
        @Json(name = "columnTypes") val columnTypes: List<ValueType>?,
        @Json(name = "rows") val rows: List<List<TableCell>>?,
        @Json(name = "link") val link: Link?,
    )

    /** [value] is a number or a string depending on [valueType]; Moshi reads both as a string. */
    @Serializable
    @JsonClass(generateAdapter = true)
    data class BlockItem(
        @Json(name = "label") val label: String,
        @Json(name = "value") val value: String,
        @Json(name = "valueType") val valueType: ValueType,
        @Json(name = "currency") val currency: String?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class TableCell(
        @Json(name = "text") val text: String?,
        @Json(name = "value") val value: SerializedBigDecimal?,
        @Json(name = "currency") val currency: String?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Link(
        @Json(name = "text") val text: String,
        @Json(name = "url") val url: String,
    )

    /** Values unknown to this app version parse as `UNKNOWN`, see `addPromotionEnumFallbackAdapters`. */
    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = MatchMode.Serializer::class)
    @JsonClass(generateAdapter = false)
    enum class MatchMode {
        @SerialName("strict")
        @Json(name = "strict")
        STRICT,

        @SerialName("linked_wallet")
        @Json(name = "linked_wallet")
        LINKED_WALLET,

        UNKNOWN,
        ;

        object Serializer : FallbackEnumSerializer<MatchMode>(generatedSerializer(), UNKNOWN)
    }

    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = BlockType.Serializer::class)
    @JsonClass(generateAdapter = false)
    enum class BlockType {
        @SerialName("text")
        @Json(name = "text")
        TEXT,

        @SerialName("block")
        @Json(name = "block")
        BLOCK,

        @SerialName("table")
        @Json(name = "table")
        TABLE,

        @SerialName("highlight")
        @Json(name = "highlight")
        HIGHLIGHT,

        UNKNOWN,
        ;

        object Serializer : FallbackEnumSerializer<BlockType>(generatedSerializer(), UNKNOWN)
    }

    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = ValueType.Serializer::class)
    @JsonClass(generateAdapter = false)
    enum class ValueType {
        @SerialName("text")
        @Json(name = "text")
        TEXT,

        @SerialName("number")
        @Json(name = "number")
        NUMBER,

        @SerialName("percent")
        @Json(name = "percent")
        PERCENT,

        @SerialName("money")
        @Json(name = "money")
        MONEY,

        UNKNOWN,
        ;

        object Serializer : FallbackEnumSerializer<ValueType>(generatedSerializer(), UNKNOWN)
    }
}