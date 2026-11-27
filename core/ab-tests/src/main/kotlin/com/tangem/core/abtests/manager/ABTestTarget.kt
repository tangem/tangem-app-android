package com.tangem.core.abtests.manager

/** Whose variant [ABTestsManager.getValue] reads. */
enum class ABTestTarget {

    /** The selected wallet, re-fetched whenever another wallet is selected. */
    SelectedWallet,

    /**
     * Every wallet on the device at launch, each fetched for its own user id together with the device id. A value
     * other than the default assigned to any of them wins, so the whole device gets it.
     */
    AnyWallet,

    /** The device id alone, the same whichever wallet is selected. */
    Device,
}