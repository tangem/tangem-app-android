package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

internal enum class RequisiteField {
    ACCOUNT_NUMBER,
    ROUTING_NUMBER,
    CLABE,
    IBAN,
    BIC,
    BENEFICIARY_NAME,
    BENEFICIARY_ADDRESS,
    BANK_NAME,
    BANK_ADDRESS,
    PAYMENT_REFERENCE,
}

internal val RequisiteField.label: String
    get() = when (this) {
        RequisiteField.ACCOUNT_NUMBER -> "Account number"
        RequisiteField.ROUTING_NUMBER -> "Routing number"
        RequisiteField.CLABE -> "CLABE"
        RequisiteField.IBAN -> "IBAN"
        RequisiteField.BIC -> "BIC/SWIFT code"
        RequisiteField.BENEFICIARY_NAME -> "Beneficiary name"
        RequisiteField.BENEFICIARY_ADDRESS -> "Beneficiary address"
        RequisiteField.BANK_NAME -> "Bank name"
        RequisiteField.BANK_ADDRESS -> "Bank address"
        RequisiteField.PAYMENT_REFERENCE -> "Reference"
    }