package com.tangem.features.tangempay.withdraw.bank.form.model

import com.tangem.domain.tangempay.model.bankofframp.BankRail
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** Ordered inputs of each form step as laid out in Figma; a business recipient has one name field instead of two. */
internal object BankWithdrawFormFields {

    const val US_COUNTRY_CODE = "US"

    val bankDetails: ImmutableList<BankWithdrawFormField> = persistentListOf(
        BankWithdrawFormField.BankName,
        BankWithdrawFormField.BankRegion,
        BankWithdrawFormField.BankCity,
        BankWithdrawFormField.BankAddressLine1,
        BankWithdrawFormField.BankPostalCode,
    )

    /**
     * The EUR account pays only the customer's own IBAN, so a SEPA holder is always a person; the partner needs the
     * bank's name and the holder's address, while the IBAN itself names the bank's country.
     */
    private val sepaRecipientDetails: ImmutableList<BankWithdrawFormField> = persistentListOf(
        BankWithdrawFormField.Iban,
        BankWithdrawFormField.BankName,
        BankWithdrawFormField.FirstName,
        BankWithdrawFormField.LastName,
        BankWithdrawFormField.Country,
        BankWithdrawFormField.Region,
        BankWithdrawFormField.City,
        BankWithdrawFormField.AddressLine1,
        BankWithdrawFormField.PostalCode,
    )

    fun recipientDetails(isBusiness: Boolean, rail: BankRail?): ImmutableList<BankWithdrawFormField> = when (rail) {
        BankRail.SPEI -> speiRecipientDetails(isBusiness)
        BankRail.SEPA -> sepaRecipientDetails
        BankRail.ACH, BankRail.WIRE, null -> usRecipientDetails(isBusiness)
    }

    private fun speiRecipientDetails(isBusiness: Boolean): ImmutableList<BankWithdrawFormField> = buildList {
        add(BankWithdrawFormField.Clabe)
        addNames(isBusiness)
    }.toImmutableList()

    private fun usRecipientDetails(isBusiness: Boolean): ImmutableList<BankWithdrawFormField> = buildList {
        add(BankWithdrawFormField.AccountNumber)
        add(BankWithdrawFormField.RoutingNumber)
        addNames(isBusiness)
        add(BankWithdrawFormField.Country)
        add(BankWithdrawFormField.Region)
        add(BankWithdrawFormField.City)
        add(BankWithdrawFormField.AddressLine1)
        add(BankWithdrawFormField.PostalCode)
    }.toImmutableList()

    private fun MutableList<BankWithdrawFormField>.addNames(isBusiness: Boolean) {
        if (isBusiness) {
            add(BankWithdrawFormField.BusinessName)
        } else {
            add(BankWithdrawFormField.FirstName)
            add(BankWithdrawFormField.LastName)
        }
    }

    /** Rain wants a two-letter state code for a US address; the rest of the world sends a free-text region. */
    fun isUsRecipientCountry(values: Map<BankWithdrawFormField, String>): Boolean =
        values[BankWithdrawFormField.Country]?.trim().equals(US_COUNTRY_CODE, ignoreCase = true)
}

/**
 * The geo API returns ISO 3166-2 ("US-NY"); Rain's address wants the bare subdivision ("NY"). The case of the
 * country part is not part of the contract, so "us-NY" is stripped just the same.
 */
internal fun String.subdivisionCode(countryCode: String): String {
    val prefix = "$countryCode-"
    return if (startsWith(prefix = prefix, ignoreCase = true)) drop(n = prefix.length) else this
}