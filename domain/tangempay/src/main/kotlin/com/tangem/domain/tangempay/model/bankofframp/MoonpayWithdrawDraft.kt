package com.tangem.domain.tangempay.model.bankofframp

import java.math.BigDecimal

data class MoonpayWithdrawDraft(
    val orderId: String,
    val productInstanceId: String,
    val amount: BigDecimal,
    val railFee: BigDecimal,
    val networkFee: BigDecimal,
    val currency: String,
    val recipientName: String,
    val accountNumberTail: String,
    val createdAtMillis: Long,
    val transferReportKey: String,
    val isTransferSigned: Boolean = false,
    val recipient: BankAccountDetails? = null,
)