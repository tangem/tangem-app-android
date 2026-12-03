package com.tangem.store.features.adoffer.impl

import androidx.datastore.preferences.core.emptyPreferences
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerDeepLinkHandler
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

internal class DefaultAdOfferTesterToolsTest {

    private val appsFlyerDeepLinkHandler: AppsFlyerDeepLinkHandler = mockk(relaxUnitFun = true)

    private val tools = DefaultAdOfferTesterTools(
        keyStore = AdOfferKeyStore(
            appPreferencesStore = createAppPreferencesStore(
                dispatchers = TestingCoroutineDispatcherProvider(),
                preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
            ),
        ),
        appsFlyerDeepLinkHandler = appsFlyerDeepLinkHandler,
    )

    @Test
    fun `GIVEN deep link values WHEN sendAppsFlyerDeepLink THEN AppsFlyer handler gets them as a deferred link`() {
        // Act
        tools.sendAppsFlyerDeepLink(deepLinkValue = "offer_tron_swap", deepLinkSub1 = "REF42", deepLinkSub2 = null)

        // Assert
        val expected = AppsFlyerDeepLink(
            deepLinkValue = "offer_tron_swap",
            afDp = null,
            deepLinkSub1 = "REF42",
            deepLinkSub2 = null,
            deepLinkSub3 = null,
            deepLinkSub4 = null,
            deepLinkSub5 = null,
            isDeferred = true,
        )
        verify(exactly = 1) { appsFlyerDeepLinkHandler.handle(expected) }
    }
}