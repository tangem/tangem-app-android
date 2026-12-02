package com.tangem.core.abtests.manager.impl

import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.abtests.manager.ABTestsUser

internal class StubABTestsManager : ABTestsManager {

    override fun init() {
        // intentionally do nothing
    }

    override fun setUserProperties(userId: String?, batch: String?, productType: String?, firmware: String?) {
        // intentionally do nothing
    }

    override fun removeUserProperties() {
        // intentionally do nothing
    }

    override suspend fun getValue(key: String, defaultValue: String, target: ABTestTarget): String = defaultValue

    override fun peekValue(key: String): String? = null

    override fun peekPayload(key: String): String? = null

    override fun getCachedValue(key: String): String? = null

    override fun getCachedValue(key: String, defaultValue: String, target: ABTestTarget): String = defaultValue

    // There is nothing to fetch, so every user is already on the defaults
    override fun hasFetchedVariants(userId: String): Boolean = true

    override fun setLaunchWallets(users: List<ABTestsUser>) {
        // intentionally do nothing
    }
}