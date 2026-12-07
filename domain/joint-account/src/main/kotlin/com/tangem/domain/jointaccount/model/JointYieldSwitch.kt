package com.tangem.domain.jointaccount.model

/** A change of Yield Mode of a joint account token that has not reached the network yet */
enum class JointYieldSwitch {
    /** Enabling still awaits signatures; a pending disabling has no value, as Yield Mode stays as it is until sent */
    ENABLE_REQUESTED,
    ENABLING,
    DISABLING,
}