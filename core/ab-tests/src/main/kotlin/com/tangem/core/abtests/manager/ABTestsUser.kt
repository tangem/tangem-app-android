package com.tangem.core.abtests.manager

/**
 * A wallet passed to [ABTestsManager.setLaunchWallets]. [userId] is the SHA-256 of the wallet id, the same user id the
 * selected wallet is fetched with; [batch], [productType] and [firmware] are the user properties experiments target.
 */
data class ABTestsUser(
    val userId: String,
    val batch: String?,
    val productType: String?,
    val firmware: String?,
)