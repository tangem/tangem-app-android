package com.tangem.domain.tangempay.model

import java.util.Locale

enum class OrderStep {
    AWAITING_DEPOSIT,
    AWAITING_SIGNATURE,
    STARTING,
    INITIALIZATION,
    ELIGIBILITY_CHECK,
    RAIN_APPROVAL,
    AWAITING_KYC,
    ACCOUNT_ISSUE,
    ACCOUNT_ACTIVATION,
    AWAITING_TERMS_ACCEPTANCE,
    AWAITING_VERIFICATION_ACTION,
    AWAITING_WALLET_SIGNATURE,
    ISSUING,
    UNKNOWN,
    ;

    companion object {
        @Suppress("CyclomaticComplexMethod")
        fun fromString(value: String?) = when (value?.uppercase(Locale.US)) {
            "AWAITING_DEPOSIT" -> AWAITING_DEPOSIT
            "AWAITING_SIGNATURE" -> AWAITING_SIGNATURE
            "STARTING" -> STARTING
            "INITIALIZATION" -> INITIALIZATION
            "ELIGIBILITY_CHECK" -> ELIGIBILITY_CHECK
            "RAIN_APPROVAL" -> RAIN_APPROVAL
            "AWAITING_KYC" -> AWAITING_KYC
            "ACCOUNT_ISSUE" -> ACCOUNT_ISSUE
            "ACCOUNT_ACTIVATION" -> ACCOUNT_ACTIVATION
            "AWAITING_TERMS_ACCEPTANCE" -> AWAITING_TERMS_ACCEPTANCE
            "AWAITING_VERIFICATION_ACTION" -> AWAITING_VERIFICATION_ACTION
            "AWAITING_WALLET_SIGNATURE" -> AWAITING_WALLET_SIGNATURE
            "ISSUING" -> ISSUING
            else -> UNKNOWN
        }
    }
}