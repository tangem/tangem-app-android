package com.tangem.data.txhistory.xrp.converter

import com.tangem.domain.txhistory.models.XrpLoadState
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpLoadStateEntity

/** A list without a row was never asked; a row that is not completed and has no marker to go on with is not started */
internal fun XrpLoadStateEntity?.toLoadState(): XrpLoadState = when {
    this == null -> XrpLoadState.NotStarted
    isCompleted -> XrpLoadState.Completed
    else -> nextMarker?.let(XrpLoadState::InProgress) ?: XrpLoadState.NotStarted
}