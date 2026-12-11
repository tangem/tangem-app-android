package com.tangem.features.earn.vault.impl.supplier

import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import kotlinx.datetime.Instant
import java.math.BigDecimal

/**
 * @property delisted markets gone from the market list that may still hold the user's money: the last known position
 * stays in the balance, marked stale, until the backend stops reporting it. Nothing else is offered for them
 * @property source   the weakest of the listed markets' sources
 */
internal data class VaultSnapshot(
    val markets: Map<VaultMarketKey, VaultMarketState>,
    val source: StatusSource,
    val delisted: Map<VaultMarketKey, VaultMarketState> = emptyMap(),
) {

    companion object {

        /** No wallet currency has a market, or vaults are off: there is nothing to wait for */
        val NoMarkets = VaultSnapshot(markets = emptyMap(), source = StatusSource.ACTUAL)

        /** The market list is being read for the first time */
        val Loading = VaultSnapshot(markets = emptyMap(), source = StatusSource.CACHE)

        /** The market list could not be read: data is missing because of a failure, not because there is no market */
        val Failed = VaultSnapshot(markets = emptyMap(), source = StatusSource.ONLY_CACHE)
    }
}

/** One wallet currency may be offered by several vaults */
internal data class VaultMarketKey(val currencyId: CryptoCurrency.ID, val vaultId: String)

/**
 * @property balance             network balance of the currency without contributions
 * @property source              the weakest of the network and the position sources
 * @property depositLockedUntil  the lock a deposit sent from the app started, before the backend counted it
 */
internal data class VaultMarketState(
    val currency: CryptoCurrency,
    val market: EarnVaultMarket,
    val address: String?,
    val balance: BigDecimal?,
    val fiatRate: BigDecimal?,
    val hasPendingTx: Boolean,
    val position: VaultPositionState,
    val source: StatusSource,
    val depositLockedUntil: Instant? = null,
)

internal val VaultMarketState.unitsLockedUntil: Instant?
    get() = listOfNotNull(position.lastKnown()?.unitsLockedUntil, depositLockedUntil).maxOrNull()

internal sealed interface VaultPositionState {

    /** The address or the first answer is not there yet */
    data object Loading : VaultPositionState

    /** The backend answered that the address holds nothing in the vault */
    data object None : VaultPositionState

    data class Loaded(val position: EarnVaultPosition) : VaultPositionState

    /** The position could not be read; [last] is the last known one, if any. Never read it as "no position" */
    data class Unknown(val last: EarnVaultPosition?) : VaultPositionState
}

/** The last known position counts: a lock or a balance read before a failed refresh still applies */
internal fun VaultPositionState.lastKnown(): EarnVaultPosition? = when (this) {
    is VaultPositionState.Loaded -> position
    is VaultPositionState.Unknown -> last
    VaultPositionState.Loading,
    VaultPositionState.None,
    -> null
}