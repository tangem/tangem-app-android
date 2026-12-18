package com.tangem.data.txhistory.xrp.converter

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.tangem.domain.txhistory.models.XrpAmount
import java.math.BigDecimal

internal const val CURRENCY = "currency"
internal const val ISSUER = "issuer"

/** The seconds between the Unix epoch and the Ripple Epoch, 2000-01-01 UTC, which the ledger counts its dates from */
internal const val RIPPLE_EPOCH_OFFSET_SECONDS = 946_684_800L

/**
 * Reads the parts of a transaction that the node sends in forms of its own and the storage keeps as JSON: an amount is
 * a string of drops or an object, the fields of a ledger object differ for each kind of object.
 */
internal object XrpLedgerJson {

    private const val VALUE = "value"

    private val moshi = Moshi.Builder().build()
    private val valueAdapter = moshi.adapter(Any::class.java)
    private val objectAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    /** The fields of a ledger object; empty when there are none or they are not JSON */
    fun parseFields(json: String?): Map<String, Any?> {
        if (json.isNullOrEmpty()) return emptyMap()

        return runCatching { objectAdapter.fromJson(json) }.getOrNull().orEmpty()
    }

    /**
     * An amount of XRP or of an issued currency. `null` when there is none, or the node sent no amount: a payment's
     * `delivered_amount` of an old ledger is `"unavailable"`.
     *
     * @param coinDecimals the decimals of XRP: drops are read as XRP with them
     */
    fun parseAmount(json: String?, coinDecimals: Int): XrpAmount? {
        if (json.isNullOrEmpty()) return null
        val value = runCatching { valueAdapter.fromJson(json) }.getOrNull()

        return value.toAmount(coinDecimals)
    }

    private fun Any?.toAmount(coinDecimals: Int): XrpAmount? = when (this) {
        is String -> toBigDecimalOrNull()?.movePointLeft(coinDecimals)?.let(XrpAmount::Xrp)
        is Map<*, *> -> {
            val currency = this[CURRENCY] as? String
            val issuer = this[ISSUER] as? String
            val value = (this[VALUE] as? String)?.toBigDecimalOrNull()

            if (currency != null && issuer != null && value != null) XrpAmount.Issued(currency, issuer, value) else null
        }
        else -> null
    }

    /** Drops as whole XRP; zero when there are none */
    fun Any?.toXrp(coinDecimals: Int): BigDecimal =
        (this as? String)?.toBigDecimalOrNull()?.movePointLeft(coinDecimals) ?: BigDecimal.ZERO

    fun Map<String, Any?>.text(name: String): String? = this[name] as? String

    fun Map<String, Any?>.obj(name: String): Map<String, Any?> =
        (this[name] as? Map<*, *>).orEmpty().mapKeys { it.key.toString() }.mapValues { it.value }

    /** A balance of an issued currency: the value of the amount object */
    fun Map<String, Any?>.issuedValue(name: String): BigDecimal? = obj(name).text(VALUE)?.toBigDecimalOrNull()
}