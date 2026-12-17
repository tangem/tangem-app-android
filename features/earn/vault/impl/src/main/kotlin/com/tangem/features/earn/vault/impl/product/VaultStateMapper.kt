package com.tangem.features.earn.vault.impl.product

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.models.StatusSource
import com.tangem.features.earn.product.api.product.EarnActionItem
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnFreshness
import com.tangem.features.earn.product.api.product.EarnInfoLayout
import com.tangem.features.earn.product.api.product.EarnLimits
import com.tangem.features.earn.product.api.product.EarnPosition
import com.tangem.features.earn.product.api.product.EarnPositionState
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.features.earn.vault.impl.apy.VaultApyPeriods
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.features.earn.vault.impl.rate.projection
import com.tangem.features.earn.vault.impl.session.withdrawalInProgress
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.lastKnown
import com.tangem.features.earn.vault.impl.supplier.unitsLockedUntil
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.datetime.Instant
import java.math.BigDecimal
import javax.inject.Inject

internal class VaultStateMapper @Inject constructor(private val timeProvider: CurrentTimeProvider) {

    fun map(state: VaultMarketState?): EarnProductState {
        if (state == null) return EarnProductState.Unavailable
        if (state.position == VaultPositionState.Loading) return EarnProductState.Loading

        val now = Instant.fromEpochMilliseconds(timeProvider.nowMillis())
        val market = state.market
        val currency = state.currency
        // A failed read keeps the last known position on screen, marked stale, rather than reading as "no position"
        val known = state.position.lastKnown()
        val position = known?.takeIf { it.isHeld }
        val freshness = freshnessOf(state, known)
        return EarnProductState.Ready(
            rate = market.displayedRate(),
            description = stringReference(market.description),
            projection = market.projection(),
            benefits = emptyList(),
            details = vaultDetailsRows(market),
            // The picker asks only that the balance covers the fee; the minimum is checked as the amount is entered
            limits = EarnLimits(minDeposit = BigDecimal.ZERO, remainingCap = null),
            apyPeriods = VaultApyPeriods.All,
            primary = primaryOf(state),
            secondary = if (position != null) listOf(withdrawOf(state, now)) else emptyList(),
            freshness = freshness,
            position = positionOf(
                positionState = state.position,
                position = position,
                freshness = freshness,
                decimals = currency.decimals,
            ),
            title = VaultTexts.vaultTitle(state.vaultName),
            subtitle = VaultTexts.vaultSubtitle(currency),
            footerNotice = lockNoticeOf(state, now),
            infoLayout = EarnInfoLayout.Strategy,
        )
    }

    private fun primaryOf(state: VaultMarketState): EarnActionItem = EarnActionItem(
        action = Deposit(),
        block = depositBlockOf(state),
        label = if (state.position == VaultPositionState.None || state.position.isEmpty()) {
            resourceReference(R.string.eth_yield_start_earning)
        } else {
            resourceReference(R.string.common_add_funds)
        },
    )

    private fun withdrawOf(state: VaultMarketState, now: Instant): EarnActionItem = EarnActionItem(
        action = Withdraw(isGaslessAllowed = true),
        block = withdrawBlockOf(state, now),
    )

    /** Only a failed read makes the snapshot stale: the first frame from the cache is still being refreshed */
    private fun freshnessOf(state: VaultMarketState, position: EarnVaultPosition?): EarnFreshness {
        val market = state.market
        return EarnFreshness(
            asOf = position?.let { minOf(market.asOf, it.asOf) } ?: market.asOf,
            isStale = market.isStale ||
                position?.isStale == true ||
                state.source == StatusSource.ONLY_CACHE ||
                state.position is VaultPositionState.Unknown,
        )
    }

    private fun positionOf(
        positionState: VaultPositionState,
        position: EarnVaultPosition?,
        freshness: EarnFreshness,
        decimals: Int,
    ): EarnPositionState = when {
        position != null -> EarnPositionState.Known(
            EarnPosition(
                cryptoAmount = position.totalBalance,
                earned = position.earned
                    .withoutRoundingDust(decimals)
                    .takeUnless { position.isEarnedStale && !position.isStale },
                description = null,
                rows = emptyList(),
                rewards = null,
                freshness = freshness,
                isEarnedShown = true,
            ),
        )
        positionState is VaultPositionState.Unknown -> EarnPositionState.Unknown
        else -> EarnPositionState.None
    }

    // The backend may round a fresh position's earnings to a few smallest units below zero
    private fun BigDecimal.withoutRoundingDust(decimals: Int): BigDecimal =
        if (signum() < 0 && movePointRight(decimals).abs() < ROUNDING_DUST_UNITS) BigDecimal.ZERO else this

    private fun VaultPositionState.isEmpty(): Boolean = this is VaultPositionState.Loaded && !position.isHeld
}

/** The product shows these blocks and the session rejects a plan with the same reason */
internal fun depositBlockOf(state: VaultMarketState): EarnBlock? = when {
    state.hasPendingTx -> PENDING_BLOCK
    !state.market.isDepositsEnabled -> DEPOSITS_PAUSED_BLOCK
    else -> null
}

internal fun withdrawBlockOf(state: VaultMarketState, now: Instant): EarnBlock? {
    val lockedUntil = state.unitsLockedUntil?.takeIf { it > now }
    val queued = state.position.lastKnown()?.takeIf { it.balance.signum() <= 0 }?.pendingWithdraw
    return when {
        state.hasPendingTx -> PENDING_BLOCK
        // The backend refuses to prepare a withdrawal of a position that is entirely queued already
        queued != null && queued.signum() > 0 -> EarnBlock(
            reason = withdrawalInProgress(amount = queued, currency = state.currency, isQueued = true),
        )
        !state.market.isWithdrawalsEnabled -> WITHDRAWALS_PAUSED_BLOCK
        lockedUntil != null -> EarnBlock(reason = VaultTexts.unitsLocked, until = lockedUntil)
        else -> null
    }
}

/** Shown only while the deposit lock is what keeps Withdraw disabled, so it never contradicts the button */
internal fun lockNoticeOf(state: VaultMarketState, now: Instant): TextReference? {
    val lockedUntil = withdrawBlockOf(state, now)?.until ?: return null
    val timeLeft = VaultDurationFormat.format(lockedUntil - now)
    return state.market.lockText()
        ?.let { lock -> VaultTexts.lockNotice(lock, timeLeft) }
        ?: VaultTexts.lockTimeLeft(timeLeft)
}

/** Unwrapping needs no vault call, so only a transaction still in the network stops it */
internal fun unwrapBlockOf(state: VaultMarketState): EarnBlock? = PENDING_BLOCK.takeIf { state.hasPendingTx }

internal fun EarnBlock.toRejection(): EarnSessionError = EarnSessionError.Rejected(reason)

private val ROUNDING_DUST_UNITS = BigDecimal(1_000)
private val PENDING_BLOCK = EarnBlock(reason = VaultTexts.previousTransactionProcessing)
private val DEPOSITS_PAUSED_BLOCK = EarnBlock(reason = VaultTexts.depositsPaused)
private val WITHDRAWALS_PAUSED_BLOCK = EarnBlock(reason = VaultTexts.withdrawalsPaused)