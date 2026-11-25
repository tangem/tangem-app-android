package com.tangem.domain.tangempay.model.bankofframp

import com.tangem.domain.tangempay.model.OrderStep
import org.joda.time.DateTime
import java.math.BigDecimal

data class BankOfframpOrderRequest(
    val amountInCents: Long,
    val chainId: Long,
    val tokenContractAddress: String,
    val tokenDecimals: Int,
    val rail: BankRail,
    val recipient: BankOfframpRecipient,
)

sealed interface BankOfframpRecipient {

    fun matchesBankAccount(id: String): Boolean

    data class Saved(val bankAccountId: String) : BankOfframpRecipient {
        override fun matchesBankAccount(id: String): Boolean = bankAccountId.equals(id, ignoreCase = true)
    }

    data class New(val details: BankAccountDetails) : BankOfframpRecipient {
        override fun matchesBankAccount(id: String): Boolean = true
    }
}

/** [bankAccountId] is null while the backend leaves it out of the order, which its contract still allows. */
data class BankOfframpOrderResult(
    val orderId: String,
    val bankAccountId: String?,
)

data class BankOfframpRoute(
    val depositAddress: String,
    val fee: OfframpFee,
    val eta: OfframpEta,
    val bankAccountId: String,
)

data class BankOfframpQuote(
    val quoteId: String,
    val bankAccountId: String,
    val feeAmount: BigDecimal?,
    val sourceAmount: BigDecimal,
    val destinationAmount: BigDecimal,
    val destinationCurrency: String,
    val exchangeRate: BigDecimal,
    val fee: OfframpFee,
    val eta: OfframpEta,
    val expiresAt: DateTime,
) {

    val sendDeadline: DateTime
        get() = expiresAt.minusSeconds(EXPIRY_MARGIN_SECONDS)

    private companion object {
        const val EXPIRY_MARGIN_SECONDS = 30
    }
}

data class BankOfframpTransfer(
    val transferId: String,
    val depositAddress: String,
    val sourceAmount: BigDecimal,
    val destinationAmount: BigDecimal,
    val expiresAt: DateTime,
)

sealed interface BankOfframpOrderState {
    data class Processing(val step: OrderStep) : BankOfframpOrderState
    data class AwaitingSignature(val payloadHash: String) : BankOfframpOrderState
    data object Completed : BankOfframpOrderState
    data object Canceled : BankOfframpOrderState
    data class Failed(val error: BankOfframpError) : BankOfframpOrderState
}

sealed interface BankOfframpSignResult {
    data object Signed : BankOfframpSignResult
    data object Cancelled : BankOfframpSignResult
}