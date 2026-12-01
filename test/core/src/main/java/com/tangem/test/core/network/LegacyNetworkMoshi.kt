@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.test.core.network

import com.squareup.moshi.FromJson
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.tangem.core.remote.moshi.NetworkMoshiConfigurer
import com.tangem.core.remote.moshi.SkipMalformedElementsAdapterFactory
import com.tangem.datasource.utils.SerializeNulls
import com.tangem.utils.annotations.RemoveWithToggle
import org.joda.time.DateTime
import org.joda.time.LocalDate
import org.joda.time.format.DateTimeFormat
import java.lang.reflect.Type
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Moshi configured as the app's `@NetworkMoshi`; pass the stream's [configurers] (enum fallbacks, polymorphic
 * adapters) so parity tests compare kotlinx with exactly what the Moshi converter does today.
 */
fun legacyNetworkMoshi(vararg configurers: NetworkMoshiConfigurer): Moshi {
    val builder = Moshi.Builder()
        .add(SerializeNullsAdapterFactory)
        .add(BigNumberAdapters)
        .add(DateTimeAdapter())
        .add(LocalDateAdapter())
        .add(SkipMalformedElementsAdapterFactory)
        .addLast(KotlinJsonAdapterFactory())

    return configurers.fold(builder) { acc, configurer -> configurer.configure(acc) }.build()
}

private object SerializeNullsAdapterFactory : JsonAdapter.Factory {

    override fun create(type: Type, annotations: MutableSet<out Annotation>, moshi: Moshi): JsonAdapter<*>? {
        if (!Types.getRawType(type).isAnnotationPresent(SerializeNulls::class.java)) return null

        return moshi.nextAdapter<Any>(this, type, annotations).serializeNulls()
    }
}

private object BigNumberAdapters {

    @FromJson
    fun bigDecimalFromJson(value: String): BigDecimal = BigDecimal(value)

    @ToJson
    fun bigDecimalToJson(value: BigDecimal): String = value.toString()

    @FromJson
    fun bigIntegerFromJson(value: String): BigInteger = BigInteger(value)

    @ToJson
    fun bigIntegerToJson(value: BigInteger): String = value.toString()
}

private class DateTimeAdapter : JsonAdapter<DateTime>() {

    @FromJson
    override fun fromJson(reader: JsonReader): DateTime? {
        return if (reader.peek() == JsonReader.Token.NULL) {
            reader.nextNull<DateTime>()
        } else {
            DateTime.parse(reader.nextString())
        }
    }

    @ToJson
    override fun toJson(writer: JsonWriter, value: DateTime?) {
        if (value != null) writer.value(value.toString()) else writer.nullValue()
    }
}

private class LocalDateAdapter : JsonAdapter<LocalDate>() {

    private val formatter = DateTimeFormat.forPattern("yyyy-MM-dd")

    @FromJson
    override fun fromJson(reader: JsonReader): LocalDate? {
        return if (reader.peek() == JsonReader.Token.NULL) {
            reader.nextNull<LocalDate>()
        } else {
            LocalDate.parse(reader.nextString(), formatter)
        }
    }

    @ToJson
    override fun toJson(writer: JsonWriter, value: LocalDate?) {
        if (value != null) writer.value(formatter.print(value)) else writer.nullValue()
    }
}