package com.tangem.features.foryou

import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal

/**
 * Answers how much more the user's own holdings could earn, across every unlocked wallet. Tokens and rates are
 * picked exactly as in the For You earn opportunities, so both places agree on what "can earn" means.
 */
interface EarnPotentialSupplier {

    operator fun invoke(): Flow<EarnPotential>
}

sealed interface EarnPotential {

    /** No holding earns yet and none has a balance that could. */
    data object Nothing : EarnPotential

    /** Something earns and no other holding has a balance that could. */
    data object AllEarning : EarnPotential

    /**
     * @property yearlyRewards what the balance not earning yet would bring in a year at current rates, in the app
     * currency
     * @property isEarning whether some holding already earns
     */
    data class Available(val yearlyRewards: BigDecimal, val isEarning: Boolean) : EarnPotential
}