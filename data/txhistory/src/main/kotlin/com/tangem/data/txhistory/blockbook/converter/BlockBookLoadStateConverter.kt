package com.tangem.data.txhistory.blockbook.converter

import com.tangem.domain.txhistory.models.BlockBookLoadState
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookLoadStateEntity

/** A list without a row was never asked; a row that is not completed and has no page to go on with is not started */
internal fun BlockBookLoadStateEntity?.toLoadState(): BlockBookLoadState = when {
    this == null -> BlockBookLoadState.NotStarted
    isCompleted -> BlockBookLoadState.Completed
    else -> nextPage?.let(BlockBookLoadState::InProgress) ?: BlockBookLoadState.NotStarted
}