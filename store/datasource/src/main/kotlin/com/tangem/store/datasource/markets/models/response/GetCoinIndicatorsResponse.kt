package com.tangem.store.datasource.markets.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedIsoDateTime
import com.tangem.domain.models.serialization.SerializedBigDecimal
import com.tangem.core.remote.json.FallbackEnumSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class GetCoinIndicatorsResponse(
    @Json(name = "assets") val assets: List<Asset>,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Asset(
        @Json(name = "symbol") val symbol: String,
        @Json(name = "indicators") val indicators: List<Indicator>,
    ) {

        /**
         * Single indicator reading for an asset
         *
         * @param type      indicator type
         * @param timeframe `24h`/`7d`/`1m` — always present, for every indicator type
         * @param value     RSI value; MACD histogram; galaxy/sentiment score (0–100);
         *                  MA_CROSS deviation of SMA50 from SMA200, in percent.
         *                  `null` for `not_available`/`insufficient_data`
         * @param label     interpreted signal
         * @param updatedAt ISO-8601 timestamp of the last stored value, or `null`
         */
        @Serializable
        @JsonClass(generateAdapter = true)
        data class Indicator(
            @Json(name = "type") val type: Type,
            @Json(name = "name") val name: String,
            @Json(name = "timeframe") val timeframe: Timeframe,
            @Json(name = "value") val value: SerializedBigDecimal?,
            @Json(name = "label") val label: Signal,
            @Json(name = "updatedAt") val updatedAt: SerializedIsoDateTime?,
        ) {

            @OptIn(ExperimentalSerializationApi::class)
            @KeepGeneratedSerializer
            @Serializable(with = Type.Serializer::class)
            @JsonClass(generateAdapter = false)
            enum class Type {
                @SerialName("rsi") @Json(name = "rsi") RSI,

                @SerialName("macd") @Json(name = "macd") MACD,

                @SerialName("ma_cross") @Json(name = "ma_cross") MA_CROSS,

                @SerialName("galaxy_score") @Json(name = "galaxy_score") GALAXY_SCORE,

                @SerialName("sentiment") @Json(name = "sentiment") SENTIMENT,

                UNKNOWN,
                ;

                object Serializer : FallbackEnumSerializer<Type>(generatedSerializer(), UNKNOWN)
            }

            @OptIn(ExperimentalSerializationApi::class)
            @KeepGeneratedSerializer
            @Serializable(with = Timeframe.Serializer::class)
            @JsonClass(generateAdapter = false)
            enum class Timeframe {
                @SerialName("24h") @Json(name = "24h") H24,

                @SerialName("7d") @Json(name = "7d") D7,

                @SerialName("1m") @Json(name = "1m") M1,

                UNKNOWN,
                ;

                object Serializer : FallbackEnumSerializer<Timeframe>(generatedSerializer(), UNKNOWN)
            }

            /**
             * Interpreted indicator signal
             *
             * `positive`/`negative`/`neutral` — interpreted signal;
             * `insufficient_data` — not enough history (e.g. MA cross without SMA200);
             * `not_available` — no data to interpret: indicator not meaningful for the asset
             * (stablecoins), or no fresh data (2+ consecutive sync misses)
             */
            @OptIn(ExperimentalSerializationApi::class)
            @KeepGeneratedSerializer
            @Serializable(with = Signal.Serializer::class)
            @JsonClass(generateAdapter = false)
            enum class Signal {
                @SerialName("positive") @Json(name = "positive") POSITIVE,

                @SerialName("negative") @Json(name = "negative") NEGATIVE,

                @SerialName("neutral") @Json(name = "neutral") NEUTRAL,

                @SerialName("insufficient_data") @Json(name = "insufficient_data") INSUFFICIENT_DATA,

                @SerialName("not_available") @Json(name = "not_available") NOT_AVAILABLE,

                UNKNOWN,
                ;

                object Serializer : FallbackEnumSerializer<Signal>(generatedSerializer(), UNKNOWN)
            }
        }
    }
}