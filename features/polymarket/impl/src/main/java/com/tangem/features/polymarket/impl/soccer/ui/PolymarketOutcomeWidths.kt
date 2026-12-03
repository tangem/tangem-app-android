package com.tangem.features.polymarket.impl.soccer.ui

internal object PolymarketOutcomeWidths {

    fun distribute(available: Int, contentWidths: List<Int>): List<Int> {
        if (contentWidths.isEmpty()) return emptyList()
        val total = available.coerceAtLeast(0)

        val equal = split(total = total, count = contentWidths.size)
        return when {
            contentWidths.zip(equal).all { (content, width) -> content <= width } -> equal
            contentWidths.sum() >= total -> proportional(total = total, contentWidths = contentWidths)
            else -> levelled(total = total, contentWidths = contentWidths)
        }
    }

    private fun levelled(total: Int, contentWidths: List<Int>): List<Int> {
        var remaining = total
        val keptWhole = mutableSetOf<Int>()
        contentWidths.indices.sortedByDescending(contentWidths::get).forEach { index ->
            val sharers = contentWidths.size - keptWhole.size
            if (contentWidths[index] * sharers > remaining) {
                keptWhole += index
                remaining -= contentWidths[index]
            }
        }

        val shared = split(total = remaining, count = contentWidths.size - keptWhole.size).iterator()
        return contentWidths.mapIndexed { index, content -> if (index in keptWhole) content else shared.next() }
    }

    private fun proportional(total: Int, contentWidths: List<Int>): List<Int> {
        val sum = contentWidths.sum().toLong()
        if (sum == 0L) return split(total = total, count = contentWidths.size)

        val widths = contentWidths.map { (total.toLong() * it / sum).toInt() }.toMutableList()
        repeat(total - widths.sum()) { index -> widths[index % widths.size]++ }
        return widths
    }

    private fun split(total: Int, count: Int): List<Int> =
        List(count) { index -> total / count + if (index < total % count) 1 else 0 }
}