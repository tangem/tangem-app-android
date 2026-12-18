package com.tangem.data.txhistory.solana.converter

import com.tangem.domain.txhistory.models.SolanaLoadState
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaLoadStateEntity

/**
 * A list without a row was never asked; a row that is not completed and has no token to go on with is not started
 */
internal fun SolanaLoadStateEntity?.toLoadState(): SolanaLoadState = when {
    this == null -> SolanaLoadState.NotStarted
    isCompleted -> SolanaLoadState.Completed
    else -> nextPaginationToken?.let(SolanaLoadState::InProgress) ?: SolanaLoadState.NotStarted
}