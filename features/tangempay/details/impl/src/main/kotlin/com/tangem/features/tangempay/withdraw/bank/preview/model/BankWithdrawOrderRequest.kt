package com.tangem.features.tangempay.withdraw.bank.preview.model

import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderRequest
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.toNewBankAccountDetails
import com.tangem.features.tangempay.withdraw.bank.model.truncatedToCents

/** The create-order payload, or null while the draft misses the amount, the source, the rail or the recipient. */
internal fun BankWithdrawDraft.toOrderRequest(): BankOfframpOrderRequest? {
    val amount = amount ?: return null
    val source = source ?: return null
    val destination = destination ?: return null
    val recipient = toRecipient() ?: return null
    return BankOfframpOrderRequest(
        amountInCents = amount.truncatedToCents().movePointRight(CENTS_SCALE).longValueExact(),
        chainId = source.chainId,
        tokenContractAddress = source.token.contractAddress,
        tokenDecimals = source.token.decimals,
        rail = destination.rail,
        recipient = recipient,
    )
}

internal fun BankWithdrawDraft.toRecipient(): BankOfframpRecipient? =
    recipient?.let { BankOfframpRecipient.Saved(bankAccountId = it.id) }
        ?: toNewBankAccountDetails()?.let(BankOfframpRecipient::New)

private const val CENTS_SCALE = 2