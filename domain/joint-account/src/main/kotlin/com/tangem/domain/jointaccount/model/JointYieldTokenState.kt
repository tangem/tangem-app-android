package com.tangem.domain.jointaccount.model

/**
 * Where a token stands in the Yield Module of a Safe, read from the network.
 *
 * @property isInitialized the module has held the token before; it stays `true` after the mode is turned off
 * @property isAllowedToSpend the allowance of the token to the module is still large enough to supply
 */
data class JointYieldTokenState(
    val isModuleDeployed: Boolean,
    val isInitialized: Boolean,
    val isActive: Boolean,
    val isAllowedToSpend: Boolean,
) {

    companion object {
        val NO_MODULE = JointYieldTokenState(
            isModuleDeployed = false,
            isInitialized = false,
            isActive = false,
            isAllowedToSpend = false,
        )
    }
}