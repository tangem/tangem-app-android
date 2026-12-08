package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormFields
import com.tangem.features.tangempay.withdraw.bank.form.model.IbanFormat

/** Answers collected for a recipient the user is adding; a step's answer stays null until that step is taken. */
internal data class NewRecipientDraft(
    /** A business recipient is always a third-party transfer; only the personal flow is asked about it. */
    val isThirdParty: Boolean? = null,
    val accountType: BankAccountType? = null,
    val fields: Map<BankWithdrawFormField, String> = emptyMap(),
    /**
     * What a picked country or state is called; [fields] keeps the code Rain's payload needs. The map always has
     * the same keys as [fields], and an empty name means the value has none — typed by hand, or nothing picked —
     * so a later step's blank entry overrides a stale name when the two maps are merged with `+`.
     */
    val displayNames: Map<BankWithdrawFormField, String> = emptyMap(),
) {

    companion object {

        /** A business recipient never sees the Type of transfer step, and Rain still requires the flag for them. */
        fun forEntry(entry: BankWithdrawEntry): NewRecipientDraft =
            NewRecipientDraft(isThirdParty = true.takeIf { entry == BankWithdrawEntry.NewBusiness })
    }
}

internal fun NewRecipientDraft.isComplete(isBusiness: Boolean, rail: BankRail): Boolean {
    val formFields = when (rail) {
        BankRail.SPEI,
        BankRail.SEPA,
        -> BankWithdrawFormFields.recipientDetails(isBusiness = isBusiness, rail = rail)
        BankRail.ACH,
        BankRail.WIRE,
        -> {
            if (isThirdParty == null || accountType == null) return false
            BankWithdrawFormFields.recipientDetails(isBusiness = isBusiness, rail = rail) +
                BankWithdrawFormFields.bankDetails
        }
    }
    return formFields.all { field -> !fields[field].isNullOrBlank() }
}

/** The order payload for a recipient added in this wizard, or null until the rail and every form step are in place. */
internal fun BankWithdrawDraft.toNewBankAccountDetails(): BankAccountDetails? {
    val isBusiness = entry == BankWithdrawEntry.NewBusiness
    val rail = destination?.rail ?: return null
    if (!newRecipient.isComplete(isBusiness = isBusiness, rail = rail)) return null
    return newRecipient.toBankAccountDetails(rail = rail, isBusiness = isBusiness)
}

internal fun NewRecipientDraft.toBankAccountDetails(rail: BankRail, isBusiness: Boolean): BankAccountDetails {
    require(isComplete(isBusiness = isBusiness, rail = rail)) { "New recipient draft is incomplete" }
    return when (rail) {
        BankRail.SPEI -> toSpeiBankAccountDetails(beneficiary(isBusiness))
        BankRail.SEPA -> toSepaBankAccountDetails()
        BankRail.ACH,
        BankRail.WIRE,
        -> toUsBankAccountDetails(rail = rail, beneficiary = beneficiary(isBusiness))
    }
}

private fun NewRecipientDraft.beneficiary(isBusiness: Boolean): Beneficiary = if (isBusiness) {
    Beneficiary.Business(name = value(BankWithdrawFormField.BusinessName))
} else {
    individual()
}

private fun NewRecipientDraft.individual() = Beneficiary.Individual(
    firstName = value(BankWithdrawFormField.FirstName),
    lastName = value(BankWithdrawFormField.LastName),
)

private fun NewRecipientDraft.toUsBankAccountDetails(rail: BankRail, beneficiary: Beneficiary): BankAccountDetails {
    return BankAccountDetails(
        currency = USD_CURRENCY,
        rail = rail,
        isThirdParty = requireNotNull(isThirdParty),
        beneficiary = beneficiary,
        beneficiaryAddress = postalAddress(
            address = RECIPIENT_ADDRESS,
            countryCode = value(BankWithdrawFormField.Country).uppercase(),
        ),
        bankName = value(BankWithdrawFormField.BankName),
        // Rain's bank rails are US-only: the form has no bank country field and the order always sends US.
        bankAddress = postalAddress(address = BANK_ADDRESS, countryCode = BankWithdrawFormFields.US_COUNTRY_CODE),
        accountNumber = value(BankWithdrawFormField.AccountNumber),
        routingNumber = value(BankWithdrawFormField.RoutingNumber),
        accountType = requireNotNull(accountType),
    )
}

/** The partner stores the IBAN without spaces and takes the bank's country from it, so no bank address is sent. */
private fun NewRecipientDraft.toSepaBankAccountDetails() = BankAccountDetails(
    currency = EUR_CURRENCY,
    rail = BankRail.SEPA,
    isThirdParty = false,
    beneficiary = individual(),
    beneficiaryAddress = postalAddress(
        address = RECIPIENT_ADDRESS,
        countryCode = value(BankWithdrawFormField.Country).uppercase(),
    ),
    bankName = value(BankWithdrawFormField.BankName),
    bankAddress = null,
    accountNumber = IbanFormat.normalize(value(BankWithdrawFormField.Iban)),
    routingNumber = null,
    accountType = null,
)

private fun NewRecipientDraft.toSpeiBankAccountDetails(beneficiary: Beneficiary) = BankAccountDetails(
    currency = MXN_CURRENCY,
    rail = BankRail.SPEI,
    isThirdParty = false,
    beneficiary = beneficiary,
    beneficiaryAddress = null,
    bankName = null,
    bankAddress = null,
    accountNumber = value(BankWithdrawFormField.Clabe),
    routingNumber = null,
    accountType = null,
)

private fun NewRecipientDraft.postalAddress(address: AddressFields, countryCode: String): PostalAddress {
    val region = fields[address.region].orEmpty().trim()
    return PostalAddress(
        line1 = value(address.line1),
        line2 = null,
        city = value(address.city),
        region = if (countryCode == BankWithdrawFormFields.US_COUNTRY_CODE) region.uppercase() else region,
        postalCode = value(address.postalCode),
        countryCode = countryCode,
    )
}

private fun NewRecipientDraft.value(field: BankWithdrawFormField): String = fields.getValue(field).trim()

private data class AddressFields(
    val region: BankWithdrawFormField,
    val city: BankWithdrawFormField,
    val line1: BankWithdrawFormField,
    val postalCode: BankWithdrawFormField,
)

private val RECIPIENT_ADDRESS = AddressFields(
    region = BankWithdrawFormField.Region,
    city = BankWithdrawFormField.City,
    line1 = BankWithdrawFormField.AddressLine1,
    postalCode = BankWithdrawFormField.PostalCode,
)

private val BANK_ADDRESS = AddressFields(
    region = BankWithdrawFormField.BankRegion,
    city = BankWithdrawFormField.BankCity,
    line1 = BankWithdrawFormField.BankAddressLine1,
    postalCode = BankWithdrawFormField.BankPostalCode,
)

private const val USD_CURRENCY = "USD"
private const val MXN_CURRENCY = "MXN"
private const val EUR_CURRENCY = "EUR"