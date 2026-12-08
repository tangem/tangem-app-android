package com.tangem.features.txhistory.converter

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkAmount
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.network.TxInfo.TransactionType
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.domain.txhistory.model.explorerHash
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.impl.R
import com.tangem.utils.StringsSigns
import com.tangem.utils.extensions.isZero
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal

/*
 * Every rule about the network fee of an on-chain transaction: whose fee it is, where its value comes from, and
 * where it surfaces. Shared by the history list, the on-chain details card and the express card — which pulls the
 * fee from its matched on-chain leg — so the three never disagree about what the user paid.
 */

// region Whose fee it is

/**
 * Whether the fee was paid by the counterparty, which drops the fee row: an incoming plain transfer. A non-withdraw
 * [TransactionType.YieldSupply.Send] is a plain transfer too and follows the same rule. So does an incentive reward
 * received on the token: a sponsored claim is paid by the backend, and the owner's own claim shows its fee on the
 * coin's side of the same transaction.
 */
internal fun TxInfo.hasForeignFee(): Boolean = !isOutgoing && (
    type is TransactionType.Transfer ||
        type is TransactionType.IncentiveClaim ||
        (type as? TransactionType.YieldSupply.Send)?.isYieldSupplyWithdraw == false
    )

/** The amount of a fee-only transaction already shows the fee, so the card does not repeat it as an info row. */
internal fun TxInfo.isFeeOnly(currency: CryptoCurrency): Boolean =
    type is TransactionType.GaslessFee || isTokenFee() || isFeeOnlyOperation(currency)

/**
 * An unrecognized contract call the wallet made itself, in a coin's own history, that moved no coin: all it cost is
 * the network fee, so the row and the details card show that fee under the plain "Network fee" title. Unlike a
 * decoded [TransactionType.NetworkFee] there is nothing to say the fee was paid *for* — the call was never
 * recognized. An **incoming** one is somebody else's call, a zero-value spam call to the wallet's address being the
 * usual case, and the fee on it is the sender's — so it stays an ordinary operation.
 */
internal fun TxInfo.isFeeOnlyOperation(currency: CryptoCurrency): Boolean = isOutgoing &&
    currency is CryptoCurrency.Coin &&
    amount.isZero() &&
    type.isUndecodedCall()

private fun TransactionType.isUndecodedCall(): Boolean =
    this is TransactionType.Operation || this is TransactionType.UnknownOperation

/** Moved no coin of its own, only paid for a token transfer */
internal fun TxInfo.isTokenFee(): Boolean = type is TransactionType.NetworkFee

/** The tokens a fee-only row paid for, when it names them */
internal fun TxInfo.feeForAmount(): SdkAmount? = (type as? TransactionType.NetworkFee)?.amount

/**
 * Whether the matched on-chain leg is the one the user paid for. Only a swap viewed from its `from` token qualifies:
 * that leg is the user's own pay-in tx. A payout leg — a swap viewed from its `to` token, or any onramp — is sent by
 * the provider, so its on-chain fee is not the user's and must never surface as "Network fee". The exception is a
 * DEX swap within one network: it pays out inside the pay-in tx, so its `to` side is matched to the user's own tx.
 */
internal val ExpressTx.isPayInLeg: Boolean
    get() = this is ExpressTx.Swap && (isOutgoing || isMatchedToPayIn())

/**
 * Who paid an Earn vault leg is decided by its role, not by [TxInfo.isOutgoing]: in a token's history that flag is the
 * transfer's direction, so a redeem the user signed reads as incoming. In the coin's history it means "the wallet sent
 * it", which is what drops a relayer's transaction carrying the operation's own hash.
 */
internal fun TxInfo.isPaidByUser(operation: EarnVaultOperation, currency: CryptoCurrency): Boolean {
    val isUserSigned = operation.userSignedHashes.any { it.equals(txHash, ignoreCase = true) }
    return isUserSigned && (currency !is CryptoCurrency.Coin || isOutgoing)
}

private fun ExpressTx.Swap.isMatchedToPayIn(): Boolean {
    val payinHash = tx.payinHash ?: return false
    return txInfo?.explorerHash.equals(payinHash, ignoreCase = true)
}

// endregion

// region The fee row

/**
 * The network-fee row of a details card, absent while the transaction carries no fee we can name — including a fee
 * that resolves to zero, which no network charges and which the card must not state ([REDACTED_TASK_KEY]).
 */
internal fun TxInfo.feeRows(currency: CryptoCurrency): ImmutableList<TxHistoryDetailsUM.InfoRowUM> =
    listOfNotNull(feeRow(currency)).toImmutableList()

private fun TxInfo.feeRow(currency: CryptoCurrency): TxHistoryDetailsUM.InfoRowUM? {
    val text = gaslessFeeAmount()?.let { gaslessFeeText(value = it, currency = currency) }
        ?: fee?.let(::nativeFeeText)
        ?: return null
    return networkFeeRow(approximateMark() + text)
}

internal fun nativeFeeRow(fee: SdkAmount, approximateMark: String): TxHistoryDetailsUM.InfoRowUM? {
    val text = nativeFeeText(fee) ?: return null
    return networkFeeRow(approximateMark + text)
}

internal fun gaslessFeeRow(amount: BigDecimal, approximateMark: String, currency: CryptoCurrency) =
    networkFeeRow(approximateMark + gaslessFeeText(value = amount, currency = currency))

private fun networkFeeRow(value: String) = TxHistoryDetailsUM.InfoRowUM(
    label = resourceReference(R.string.common_network_fee_title),
    value = stringReference(value),
    isValueHideable = true,
)

/**
 * A gaslessly sent transaction was paid for with a transfer of its own currency, and the native fee in [TxInfo.fee]
 * was paid by the relayer instead — so the gasless leg, when there is one, is the fee the user really paid.
 */
internal fun TxInfo.gaslessFeeAmount(): BigDecimal? {
    val gaslessFee = if (type is TransactionType.GaslessFee) this else (this as? TxInfo.MultiTransfer)?.gaslessFee
    return gaslessFee?.amount?.takeIf { !it.isZero() }
}

private fun gaslessFeeText(value: BigDecimal, currency: CryptoCurrency): String =
    value.format { crypto(cryptoCurrency = currency, ignoreSymbolPosition = true) }

private fun nativeFeeText(fee: SdkAmount): String? {
    val value = fee.value?.takeIf { !it.isZero() } ?: return null
    return value.format { crypto(symbol = fee.currencySymbol, decimals = fee.decimals, ignoreSymbolPosition = true) }
}

// endregion

// region The fee as the row's own amount

/** The value a row shows: a fee-only transaction moved no coin of its own, so it shows the fee it paid. */
internal fun TxInfo.amountOrFee(currency: CryptoCurrency): BigDecimal =
    if (showsFeeAsAmount(currency)) fee?.value ?: amount else amount

/** The same substitution for the details card, which renders the value as a signed [TextReference]. */
internal fun TxInfo.feeAmountText(currency: CryptoCurrency): TextReference? {
    if (!showsFeeAsAmount(currency)) return null
    val feeValue = fee?.value ?: return null
    val formatted = feeValue.format { crypto(cryptoCurrency = currency, ignoreSymbolPosition = true) }
    val outgoingSign = "${StringsSigns.MINUS_SIGN}${StringsSigns.THIN_SPACE}"
    val prefix = if (readsFailed(currency)) "" else outgoingSign
    return stringReference((prefix + approximateMark() + formatted).trim())
}

internal fun TxInfo.showsFeeAsAmount(currency: CryptoCurrency): Boolean = isTokenFee() || isFeeOnlyOperation(currency)

/** A joint account's fee is the refund cap the operation was signed with, not what was paid */
internal fun TxInfo.approximateMark(): String = if (type is TransactionType.Joint) StringsSigns.TILDE_SIGN else ""

// endregion

// region The status a fee row reads as

/**
 * The status the history row and the details header show. A transaction that is nothing but a network fee never
 * reads failed: the validators processed it and the gas left the balance whatever the call it paid for did, so
 * striking its amount through in red would tell the user a fee they were charged was not taken ([REDACTED_TASK_KEY]). Until
 * the node confirms it the fee is not settled either, so pending stays pending; the operation the fee paid for is a
 * transaction of its own and keeps the status the node gave it.
 */
internal fun TxInfo.displayedStatus(currency: CryptoCurrency): TxInfo.TransactionStatus =
    if (status is TxInfo.TransactionStatus.Failed && isFeeOnly(currency)) {
        TxInfo.TransactionStatus.Confirmed
    } else {
        status
    }

/** Whether the transaction reads as failed — the state that strikes an amount through and paints it red. */
internal fun TxInfo.readsFailed(currency: CryptoCurrency): Boolean =
    displayedStatus(currency) is TxInfo.TransactionStatus.Failed

// endregion