package com.tangem.data.earn.repository.batch

import com.tangem.domain.models.earn.EarnTokenWithCurrency
import java.math.BigDecimal

/**
 * The server sorts the Earn list by APY, descending, so a vault row goes right before the first server row with a lower
 * APY: on a tie the server row stays first. A vault row no loaded page has room for yet waits for the next one, and
 * the last page takes all that are left.
 */
internal object EarnVaultRows {

    data class Merged(
        val items: List<EarnTokenWithCurrency>,
        val pending: List<EarnTokenWithCurrency>,
    )

    private val EarnTokenWithCurrency.rate: BigDecimal
        get() = earnToken.apy?.toBigDecimalOrNull() ?: BigDecimal.ZERO

    fun merge(items: List<EarnTokenWithCurrency>, pending: List<EarnTokenWithCurrency>, isLastPage: Boolean): Merged {
        val queue = ArrayDeque(sorted(pending))
        val merged = buildList {
            items.forEach { item ->
                while (queue.isNotEmpty() && queue.first().rate > item.rate) {
                    add(queue.removeFirst())
                }
                add(item)
            }
            if (isLastPage) {
                addAll(queue)
                queue.clear()
            }
        }

        return Merged(items = merged, pending = queue.toList())
    }

    private fun sorted(rows: List<EarnTokenWithCurrency>): List<EarnTokenWithCurrency> = rows.sortedWith(
        compareByDescending<EarnTokenWithCurrency> { it.rate }.thenBy { it.earnToken.vault?.name.orEmpty() },
    )
}