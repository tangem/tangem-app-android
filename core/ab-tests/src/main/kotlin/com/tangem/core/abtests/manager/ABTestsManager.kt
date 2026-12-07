package com.tangem.core.abtests.manager

interface ABTestsManager {

    fun init()

    fun setUserProperties(userId: String?, batch: String?, productType: String?, firmware: String?)

    fun removeUserProperties()

    /**
     * The variant of [target]: waits a bounded time for its fetch and tracks an exposure of the value it returns, if
     * one is assigned.
     */
    suspend fun getValue(key: String, defaultValue: String, target: ABTestTarget = ABTestTarget.SelectedWallet): String

    /** The value already on the device: never waits for a fetch and tracks no exposure. Null if there is none yet. */
    fun peekValue(key: String): String?

    /** The payload of the variant already on the device, as JSON text; the same terms as [peekValue]. */
    fun peekPayload(key: String): String?

    /**
     * The value already on the device: never waits for a fetch. An assigned value tracks an exposure; null, with no
     * exposure, if there is none yet.
     */
    fun getCachedValue(key: String): String?

    /**
     * The value of [target] already on the device: never waits for a fetch. An assigned value tracks an exposure;
     * [defaultValue], with no exposure, if there is none yet.
     */
    fun getCachedValue(key: String, defaultValue: String, target: ABTestTarget): String

    /**
     * Whether the variants on the device were fetched for [userId] in this launch and no other user was set since.
     * Until then they may be another user's, left by an earlier launch.
     */
    fun hasFetchedVariants(userId: String): Boolean

    /** The wallets [ABTestTarget.AnyWallet] reads. Only the first call of a launch counts. */
    fun setLaunchWallets(users: List<ABTestsUser>)
}