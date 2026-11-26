package com.tangem.domain.managetokens.model

import com.tangem.domain.managetokens.model.ManagedCryptoCurrency.SourceNetwork

/**
 * Display group of a token network in the network lists of Manage tokens and Choose network.
 * Declaration order is display order.
 */
enum class NetworkRank {
    FEATURED,
    POPULAR,
    MAIN,
    MAIN_L2,
    OTHER,
    ;

    companion object {

        /** [isFeatured] wins over [isPopular]; the backend forbids both, the app still picks one. */
        fun of(isFeatured: Boolean, isPopular: Boolean, isMainNetwork: Boolean, isL2Network: Boolean): NetworkRank {
            return when {
                isFeatured -> FEATURED
                isPopular -> POPULAR
                isMainNetwork && isL2Network -> MAIN_L2
                isMainNetwork -> MAIN
                else -> OTHER
            }
        }
    }
}

val SourceNetwork.rank: NetworkRank
    get() = NetworkRank.of(
        isFeatured = isFeatured,
        isPopular = isPopular,
        isMainNetwork = this is SourceNetwork.Main,
        isL2Network = this is SourceNetwork.Main && isL2Network,
    )

/**
 * Orders networks by [NetworkRank]. The sort is stable, so networks of one rank keep the incoming order —
 * the backend sends them by liquidity.
 */
fun <T> List<T>.rankedForDisplay(rankOf: (T) -> NetworkRank): List<T> = sortedBy(rankOf)