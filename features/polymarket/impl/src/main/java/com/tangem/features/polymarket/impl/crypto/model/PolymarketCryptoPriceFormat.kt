package com.tangem.features.polymarket.impl.crypto.model

import com.tangem.core.ui.format.bigdecimal.anyDecimals
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.features.polymarket.impl.common.PolymarketConst
import java.math.BigDecimal
import java.util.Locale

/** A coin's price the way the Up/Down screen states it: in USD, with six significant digits. */
internal object PolymarketCryptoPriceFormat {

    private const val SIGNIFICANT_DIGITS = 6
    private const val MIN_FRACTION_DIGITS = 2
    private const val MAX_FRACTION_DIGITS = 8

    /** Fraction digits that give a price the size of [reference] six significant digits, from 2 to 8. */
    fun fractionDigits(reference: BigDecimal?): Int {
        if (reference == null || reference.signum() == 0) return MIN_FRACTION_DIGITS
        val integerDigits = reference.precision() - reference.scale()
        return (SIGNIFICANT_DIGITS - integerDigits).coerceIn(MIN_FRACTION_DIGITS, MAX_FRACTION_DIGITS)
    }

    fun format(price: BigDecimal?, fractionDigits: Int, locale: Locale = Locale.getDefault()): String = price.format {
        fiat(
            fiatCurrencyCode = PolymarketConst.USD_CODE,
            fiatCurrencySymbol = PolymarketConst.USD_SYMBOL,
            locale = locale,
        ).anyDecimals(fractionDigits)
    }
}