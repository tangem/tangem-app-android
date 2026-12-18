package com.tangem.feature.wallet.presentation.router

import com.tangem.core.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

internal class DefaultWalletRouterTest {

    private val router: Router = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val walletRouter = DefaultWalletRouter(
        router = router,
        urlOpener = urlOpener,
    )

    @Test
    fun `WHEN openPolymarket is called THEN pushes PolymarketFeatureEntry with ACCOUNT_ROW source`() {
        // Arrange
        val userWalletId = UserWalletId("0102")

        // Act
        walletRouter.openPolymarket(userWalletId = userWalletId)

        // Assert
        verify(exactly = 1) {
            router.push(
                route = PolymarketFeatureEntry(
                    userWalletId = userWalletId,
                    entrySource = PolymarketEntrySource.ACCOUNT_ROW,
                ),
            )
        }
    }
}