package com.tangem.domain.tangempay.model

data class BankDetails(
    val credentials: List<BankCredentials>,
    val onrampFees: List<AccountFee>?,
)