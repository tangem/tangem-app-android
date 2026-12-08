package com.tangem.features.tangempay.withdraw.bank.form.model

import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.withdraw.toShortName

/**
 * Saved recipients of the typed number's rail — SPEI for a CLABE, SEPA for an IBAN, the US rails for an account
 * number — whose number starts with what the user has typed, sorted by the name the suggestion shows; a blank prefix
 * suggests nothing, and a fully typed number still suggests its own account.
 */
internal object BankAccountSuggestions {

    private val US_RAILS = setOf(BankRail.ACH, BankRail.WIRE)

    fun match(accounts: List<BankAccount>, field: BankWithdrawFormField, prefix: String): List<BankAccount> {
        val needle = prefix.trim()
        if (needle.isEmpty()) return emptyList()
        return accounts
            .filter { account -> field.suggests(account) }
            .filter { account -> numberOf(account).startsWith(needle) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.details.beneficiary.toShortName() })
    }

    /** The number as the field holds it: an IBAN is typed compact, while the backend may keep it grouped. */
    fun numberOf(account: BankAccount): String = when (account.details.rail) {
        BankRail.SEPA -> IbanFormat.normalize(account.details.accountNumber)
        BankRail.ACH, BankRail.WIRE, BankRail.SPEI, null -> account.details.accountNumber
    }

    private fun BankWithdrawFormField.suggests(account: BankAccount): Boolean = when (this) {
        BankWithdrawFormField.Clabe -> account.details.rail == BankRail.SPEI
        BankWithdrawFormField.Iban -> account.details.rail == BankRail.SEPA
        BankWithdrawFormField.AccountNumber -> account.details.rail.let { it == null || it in US_RAILS }
        else -> false
    }
}

internal val BankWithdrawFormField.canSuggestSavedRecipients: Boolean
    get() = this == BankWithdrawFormField.AccountNumber ||
        this == BankWithdrawFormField.Clabe ||
        this == BankWithdrawFormField.Iban