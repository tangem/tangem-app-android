package com.tangem.data.txhistory.type

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.type.TxAmount
import java.math.BigDecimal

/**
 * What the call is: its [selector] as the first record gives it, the [known] method that selector stands for (the
 * one inside `upgradeToAndCall` when the call is wrapped), the [name] the provider gives it, `null` for an
 * unverified contract, and the [callData] the arguments are read from
 */
internal class Method(
    val selector: String?,
    val known: KnownMethod?,
    val name: String?,
    val callData: String?,
)

/**
 * What the rules ask of a call to tell a contract call from a plain transfer: where it went, whether it has a name,
 * who signed it, whether it failed or moved no coin, whether it left transfers behind, and what it carried
 */
@Suppress("LongParameterList")
internal class CallShape(
    val to: String?,
    val hasName: Boolean,
    val isOutgoing: Boolean,
    val isFailed: Boolean,
    val isValueZero: Boolean,
    val hasTransfers: Boolean,
    val callData: String?,
)

internal class Leg(
    val from: String,
    val to: String?,
    val currency: CryptoCurrency,
    val value: BigDecimal,
    val isOutgoing: Boolean,
) {
    val tokenContract: String? = (currency as? CryptoCurrency.Token)?.contractAddress

    val assetKey: String = tokenContract?.toComparableContract().orEmpty()

    val isToSelf: Boolean = from.equals(to, ignoreCase = true)

    /** The other side of the leg: where it went when the account gave it, where it came from otherwise */
    val counterparty: String? = if (isOutgoing) to else from
}

/** A leg to the account itself moves nothing: it is left out, unless there is nothing else to say what was done */
internal fun List<Leg>.withoutMovesToSelf(): List<Leg> = filterNot(Leg::isToSelf).ifEmpty { this }

/** A leg to an address that collects the fee of the transaction is the fee, not a part of what it did */
internal fun Leg.isFeeTo(feeCollectors: Set<String>): Boolean = isOutgoing && to?.lowercase() in feeCollectors

/** What the legs moved when they are of one asset, `null` when there are none or they are of several */
internal fun List<Leg>.singleAsset(): TxAmount? = groupBy(Leg::assetKey).values.singleOrNull()?.total()

/** The legs of the asset that came first, summed: the fee is paid in one token and a leg of another is skipped */
internal fun List<Leg>.firstAsset(): TxAmount = groupBy(Leg::assetKey).values.first().total()

internal fun List<Leg>.firstAssetOrNull(): TxAmount? = groupBy(Leg::assetKey).values.firstOrNull()?.total()

private fun List<Leg>.total(): TxAmount =
    TxAmount(currency = first().currency, value = fold(BigDecimal.ZERO) { sum, leg -> sum + leg.value })