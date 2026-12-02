package com.tangem.data.polymarket.quote

import com.tangem.domain.polymarket.model.PolymarketBuyBook
import com.tangem.grow.datasource.polymarket.socket.PolymarketMarketEventDto
import java.math.BigDecimal
import java.util.TreeMap

/** One asset on one connection. Only a full snapshot establishes depth after reconnect or an unreadable delta. */
internal class PolymarketBuyBookTracker {
    private val asks = TreeMap<BigDecimal, BigDecimal>()
    private val bids = TreeMap<BigDecimal, BigDecimal>()
    private var hasDepth = false
    private var timestamp = -1L
    private var latest: PolymarketBuyBook? = null

    fun apply(event: PolymarketMarketEventDto): PolymarketBuyBook? {
        when (event) {
            is PolymarketMarketEventDto.Book -> if (accept(event.timestamp)) {
                asks.clear()
                bids.clear()
                hasDepth = event.asks.all { set(asks, it.price, it.size) } &&
                    event.bids.all { set(bids, it.price, it.size) }
                latest = if (hasDepth) publish(bids.lastEntry()?.key, asks.firstEntry()?.key) else null
            }
            is PolymarketMarketEventDto.PriceChange -> if (accept(event.timestamp)) {
                applyChanges(event.priceChanges)
            }
            is PolymarketMarketEventDto.BestBidAsk -> if (accept(event.timestamp)) {
                latest = publish(event.bestBid.toBigDecimalOrNull(), event.bestAsk.toBigDecimalOrNull())
            }
            is PolymarketMarketEventDto.LastTradePrice, is PolymarketMarketEventDto.Unknown -> Unit
        }
        return latest
    }

    private fun applyChanges(changes: List<PolymarketMarketEventDto.Change>) {
        val last = changes.lastOrNull() ?: return
        hasDepth = hasDepth && changes.all { change ->
            when (change.side) {
                "BUY" -> set(bids, change.price, change.size)
                "SELL" -> set(asks, change.price, change.size)
                else -> false
            }
        }
        latest = publish(last.bestBid?.toBigDecimalOrNull(), last.bestAsk?.toBigDecimalOrNull())
    }

    private fun accept(raw: String): Boolean {
        val time = raw.toLongOrNull() ?: return false
        if (time < timestamp) return false
        timestamp = time
        return true
    }

    private fun publish(bid: BigDecimal?, ask: BigDecimal?): PolymarketBuyBook {
        val bestAsk = ask?.stripTrailingZeros()?.takeIf { it.signum() > 0 && it < BigDecimal.ONE }
        val bestBid = bid?.stripTrailingZeros()?.takeIf { it.signum() > 0 }
        val isDepthConsistent = hasDepth && bestAsk == asks.firstEntry()?.key && bestBid == bids.lastEntry()?.key &&
            (bestAsk == null || bestBid == null || bestBid < bestAsk)
        return PolymarketBuyBook(
            bestAsk,
            if (isDepthConsistent) asks.map { PolymarketBuyBook.Level(it.key, it.value) } else null,
        )
    }

    private fun set(side: TreeMap<BigDecimal, BigDecimal>, rawPrice: String?, rawSize: String?): Boolean {
        val price = rawPrice?.toBigDecimalOrNull()?.stripTrailingZeros() ?: return false
        val size = rawSize?.toBigDecimalOrNull() ?: return false
        if (price < BigDecimal.ZERO || price > BigDecimal.ONE || size < BigDecimal.ZERO) return false
        if (price.signum() == 0 || size.signum() == 0) side.remove(price) else side[price] = size
        return true
    }
}