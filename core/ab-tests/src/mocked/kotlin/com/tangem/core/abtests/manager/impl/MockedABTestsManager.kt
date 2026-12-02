package com.tangem.core.abtests.manager.impl

import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager

/**
 * Mocked builds have no experiments backend: a UI test assigns a variant by setting the `uitest.abtests.<key>` system
 * property in the app process, its payload by `uitest.abtests.<key>.payload`, and every other key stays unassigned.
 */
internal class MockedABTestsManager : ABTestsManager by StubABTestsManager() {

    override suspend fun getValue(key: String, defaultValue: String, target: ABTestTarget): String =
        peekValue(key) ?: defaultValue

    override fun peekValue(key: String): String? = System.getProperty("$PROPERTY_PREFIX$key")

    override fun peekPayload(key: String): String? = System.getProperty("$PROPERTY_PREFIX$key$PAYLOAD_SUFFIX")

    override fun getCachedValue(key: String): String? = peekValue(key)

    override fun getCachedValue(key: String, defaultValue: String, target: ABTestTarget): String =
        peekValue(key) ?: defaultValue

    private companion object {
        const val PROPERTY_PREFIX = "uitest.abtests."
        const val PAYLOAD_SUFFIX = ".payload"
    }
}