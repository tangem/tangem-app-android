package com.tangem.data.txhistory.xrp.converter

/** The name an issued currency is shown under */
internal object XrpCurrencyCode {

    private const val HEX_LENGTH = 40
    private const val HEX_RADIX = 16
    private const val HEX_DIGITS_PER_BYTE = 2
    private val PRINTABLE_ASCII = 0x20..0x7E

    /**
     * The ledger names a currency by three characters or by 20 bytes. The bytes of a longer code are its ASCII letters
     * padded with zeros (`524C555344…` is `RLUSD`); bytes that are no text, as in the code of an AMM pool's share, stay
     * as the hex they were.
     */
    fun symbolOf(code: String): String {
        if (code.length != HEX_LENGTH || !code.all { it.isHexDigit() }) return code

        val bytes = code.chunked(HEX_DIGITS_PER_BYTE).map { it.toInt(HEX_RADIX) }.dropLastWhile { it == 0 }
        if (bytes.isEmpty() || !bytes.all { it in PRINTABLE_ASCII }) return code

        return bytes.joinToString(separator = "") { it.toChar().toString() }
    }

    /** What the app calls the token of an issued currency: the code and the issuer, as the SDK writes it */
    fun contractOf(code: String, issuer: String): String = "$code.$issuer"

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
}