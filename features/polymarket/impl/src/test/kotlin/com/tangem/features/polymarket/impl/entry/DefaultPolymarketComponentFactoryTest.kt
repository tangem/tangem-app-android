package com.tangem.features.polymarket.impl.entry

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.polymarket.api.PolymarketComponent
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Test

internal class DefaultPolymarketComponentFactoryTest {

    private val context: AppComponentContext = mockk()
    private val params = slot<PolymarketComponent.Params>()
    private val polymarketComponentFactory: PolymarketComponent.Factory = mockk {
        every { create(context = any(), params = capture(params)) } returns mockk()
    }

    private val factory = DefaultPolymarketComponentFactory(polymarketComponentFactory)

    @Test
    fun `GIVEN an entry with a wallet WHEN created THEN the feature opens for it without welcome-first`() {
        // Act
        factory.create(
            context,
            PolymarketFeatureEntry(userWalletId = USER_WALLET_ID, entrySource = PolymarketEntrySource.DEEPLINK),
        )

        // Assert
        assertThat(params.captured).isEqualTo(
            PolymarketComponent.Params(userWalletId = USER_WALLET_ID, entrySource = PolymarketEntrySource.DEEPLINK),
        )
    }

    @Test
    fun `GIVEN a welcome-first entry WHEN created THEN its source reaches the feature`() {
        // Act
        factory.create(
            context,
            PolymarketFeatureEntry(welcomeFirstSource = AnalyticsParam.ScreensSources.AllServices),
        )

        // Assert
        assertThat(params.captured).isEqualTo(
            PolymarketComponent.Params(
                userWalletId = null,
                welcomeFirstSource = AnalyticsParam.ScreensSources.AllServices,
            ),
        )
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}