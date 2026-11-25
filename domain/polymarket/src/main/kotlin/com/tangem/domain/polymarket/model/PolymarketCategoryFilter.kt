package com.tangem.domain.polymarket.model

sealed class PolymarketCategoryFilter(val value: String) {

    data object Games : PolymarketCategoryFilter("games")

    data object Props : PolymarketCategoryFilter("props")

    /** A time filter of the crypto subcategories: the length of an Up/Down window, or how soon an event ends. */
    sealed class CryptoPeriod(value: String) : PolymarketCategoryFilter(value) {

        data object FiveMinutes : CryptoPeriod("5m")

        data object FifteenMinutes : CryptoPeriod("15m")

        data object OneHour : CryptoPeriod("1h")

        data object FourHours : CryptoPeriod("4h")

        data object Daily : CryptoPeriod("daily")

        data object Today : CryptoPeriod("today")

        data object Future : CryptoPeriod("future")
    }

    data class Unknown(val rawValue: String) : PolymarketCategoryFilter(rawValue)

    companion object {

        private val known: List<PolymarketCategoryFilter> by lazy {
            listOf(
                Games,
                Props,
                CryptoPeriod.FiveMinutes,
                CryptoPeriod.FifteenMinutes,
                CryptoPeriod.OneHour,
                CryptoPeriod.FourHours,
                CryptoPeriod.Daily,
                CryptoPeriod.Today,
                CryptoPeriod.Future,
            )
        }

        fun fromValue(value: String): PolymarketCategoryFilter =
            known.firstOrNull { it.value == value } ?: Unknown(value)
    }
}