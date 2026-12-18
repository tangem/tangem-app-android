package com.tangem.features.txhistory.joint.operation.model

import com.tangem.domain.jointaccount.model.JointOperationSignerState.Answer

/** What the user has done to the operation on this screen, ahead of what the backend reports */
internal data class JointOperationUserActions(
    val progress: Progress = Progress.IDLE,
    val outcome: Outcome = Outcome.None,
) {

    val isGone: Boolean get() = outcome == Outcome.Gone

    val isDeleted: Boolean get() = outcome == Outcome.Deleted

    val answer: Answer? get() = (outcome as? Outcome.Answered)?.answer

    val isBusy: Boolean get() = progress != Progress.IDLE || isDeleted

    /** An operation that is gone stays gone whatever happens next */
    fun withOutcome(next: Outcome): JointOperationUserActions = if (isGone) this else copy(outcome = next)

    enum class Progress { IDLE, SIGNING, REFUSING }

    sealed interface Outcome {
        data object None : Outcome
        data class Answered(val answer: Answer) : Outcome
        data object Deleted : Outcome
        data object Gone : Outcome
    }
}