package com.tangem.data.txhistory.type

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxType
import java.math.BigDecimal

/**
 * One movement of an asset for the account, as the provider's records give it
 *
 * @property amount how much moved, never negative
 * @property isOutgoing the account gave it
 * @property counterparty the other side, `null` when the record does not name one address
 */
internal class Movement(
    val amount: BigDecimal,
    val isOutgoing: Boolean,
    val counterparty: String?,
)

/**
 * The transfer of one asset that [movements] add up to. Incoming movements count plus and outgoing ones minus, so
 * what went out and came back cancels and the sign of the net is the direction; when the net is zero the first
 * movement says it. The counterparty is the one address all the movements of that direction share, otherwise `null`.
 *
 * @param movements the movements of [currency], not empty
 */
internal fun netTransfer(currency: CryptoCurrency, movements: List<Movement>): TxType.Transfer {
    val net = movements.fold(BigDecimal.ZERO) { sum, movement ->
        if (movement.isOutgoing) sum - movement.amount else sum + movement.amount
    }
    val isOutgoing = if (net.signum() == 0) movements.first().isOutgoing else net.signum() < 0
    val counterparties = movements
        .filter { it.isOutgoing == isOutgoing }
        .distinctBy { it.counterparty?.lowercase() }

    return TxType.Transfer(
        amount = TxAmount(currency = currency, value = net.abs()),
        isOutgoing = isOutgoing,
        counterparty = counterparties.singleOrNull()?.counterparty,
    )
}

/**
 * The transfer the legs add up to, `null` when they are none or are of several assets: that is no simple transfer.
 * A fee leg must be taken out of [this] before.
 */
internal fun List<Leg>.toTransferOrNull(): TxType.Transfer? {
    if (distinctBy(Leg::assetKey).size != 1) return null

    return netTransfer(
        currency = first().currency,
        movements = map { Movement(it.value, it.isOutgoing, it.counterparty) },
    )
}