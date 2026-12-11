package com.tangem.data.txhistory.etherscan.converter

import com.tangem.domain.txhistory.models.EtherscanLoadState
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanLoadStateEntity

/** A list without a row was never asked; a row that is not completed and has no block to go on with is not started */
internal fun EtherscanLoadStateEntity?.toLoadState(): EtherscanLoadState = when {
    this == null -> EtherscanLoadState.NotStarted
    isCompleted -> EtherscanLoadState.Completed
    else -> nextEndBlock?.let(EtherscanLoadState::InProgress) ?: EtherscanLoadState.NotStarted
}