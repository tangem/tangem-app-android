package com.tangem.features.tangempay.withdraw.bank.form.model

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankRail

/**
 * The IBAN of a SEPA recipient: the field keeps it compact and upper-case, as the partner stores it, and it is
 * judged by its country first, so an IBAN from outside SEPA reads as unsupported even before its length or checksum.
 */
internal object IbanFormat {

    private const val MAX_LENGTH = 34
    private const val COUNTRY_LENGTH = 2
    private const val HEADER_LENGTH = 4
    private const val TAIL_LENGTH = 4
    private const val GROUP_SIZE = 4
    private const val ELLIPSIS = "…"
    private const val LETTER_BASE = 10
    private const val DIGIT_SHIFT = 10
    private const val LETTER_SHIFT = 100
    private const val MOD_97 = 97
    private val SHAPE = Regex("^[A-Z]{2}[0-9]{2}[A-Z0-9]+$")

    /** SEPA scheme countries, each with its IBAN length from the SWIFT IBAN registry. */
    private val SEPA_IBAN_LENGTHS = mapOf(
        "AD" to 24,
        "AL" to 28,
        "AT" to 20,
        "BE" to 16,
        "BG" to 22,
        "CH" to 21,
        "CY" to 28,
        "CZ" to 24,
        "DE" to 22,
        "DK" to 18,
        "EE" to 20,
        "ES" to 24,
        "FI" to 18,
        "FR" to 27,
        "GB" to 22,
        "GI" to 23,
        "GR" to 27,
        "HR" to 21,
        "HU" to 28,
        "IE" to 22,
        "IS" to 26,
        "IT" to 27,
        "LI" to 21,
        "LT" to 20,
        "LU" to 20,
        "LV" to 21,
        "MC" to 27,
        "MD" to 24,
        "ME" to 22,
        "MK" to 19,
        "MT" to 31,
        "NL" to 18,
        "NO" to 15,
        "PL" to 28,
        "PT" to 25,
        "RO" to 24,
        "SE" to 24,
        "SI" to 19,
        "SK" to 24,
        "SM" to 27,
        "VA" to 22,
    )

    /** What the field keeps of typed or pasted text: Latin letters and digits, upper-cased, at most 34. */
    fun sanitize(input: String): String = input
        .filter { char -> char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' }
        .uppercase()
        .take(MAX_LENGTH)

    fun normalize(iban: String): String = iban.filterNot(Char::isWhitespace).uppercase()

    fun group(iban: String): String = normalize(iban).chunked(GROUP_SIZE).joinToString(separator = " ")

    fun mask(iban: String): String {
        val normalized = normalize(iban)
        if (normalized.length <= HEADER_LENGTH + TAIL_LENGTH) return normalized
        return "${normalized.take(HEADER_LENGTH)} $ELLIPSIS ${normalized.takeLast(TAIL_LENGTH)}"
    }

    fun validate(iban: String): BankWithdrawFieldError? {
        val normalized = normalize(iban)
        val country = normalized.take(COUNTRY_LENGTH)
        val isCountryCode = country.length == COUNTRY_LENGTH && country.all { it in 'A'..'Z' }
        val expectedLength = SEPA_IBAN_LENGTHS[country]
        return when {
            isCountryCode && expectedLength == null -> BankWithdrawFieldError.IbanOutsideSepa
            !SHAPE.matches(normalized) || normalized.length != expectedLength || !hasValidChecksum(normalized) ->
                BankWithdrawFieldError.InvalidIban
            else -> null
        }
    }

    /** ISO 13616: with the first four characters moved to the end and letters read as 10–35, the IBAN is 1 mod 97. */
    private fun hasValidChecksum(iban: String): Boolean {
        val rearranged = iban.drop(HEADER_LENGTH) + iban.take(HEADER_LENGTH)
        val remainder = rearranged.fold(initial = 0) { acc, char ->
            val value = Character.getNumericValue(char)
            val shift = if (value >= LETTER_BASE) LETTER_SHIFT else DIGIT_SHIFT
            (acc * shift + value) % MOD_97
        }
        return remainder == 1
    }
}

internal val BankAccountDetails.shownAccountNumber: String
    get() = when (rail) {
        BankRail.SEPA -> IbanFormat.mask(accountNumber)
        BankRail.ACH,
        BankRail.WIRE,
        BankRail.SPEI,
        null,
        -> accountNumber
    }

/** Shows a compact IBAN in groups of four, as banks print it, without putting the spaces into the value. */
internal object IbanVisualTransformation : VisualTransformation {

    private const val GROUP_SIZE = 4

    override fun filter(text: AnnotatedString): TransformedText {
        val grouped = text.text.chunked(GROUP_SIZE).joinToString(separator = " ")
        return TransformedText(text = AnnotatedString(grouped), offsetMapping = GroupOffsetMapping(text.length))
    }

    private class GroupOffsetMapping(private val originalLength: Int) : OffsetMapping {

        override fun originalToTransformed(offset: Int): Int = offset + (offset - 1).coerceAtLeast(0) / GROUP_SIZE

        override fun transformedToOriginal(offset: Int): Int =
            (offset - offset / (GROUP_SIZE + 1)).coerceIn(0, originalLength)
    }
}