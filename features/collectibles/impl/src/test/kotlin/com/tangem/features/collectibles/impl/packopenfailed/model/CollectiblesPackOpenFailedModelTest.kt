package com.tangem.features.collectibles.impl.packopenfailed.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.packopenfailed.CollectiblesPackOpenFailedComponent
import com.tangem.features.collectibles.impl.support.CollectiblesSupportChatRouteFactory
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class CollectiblesPackOpenFailedModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val router: Router = mockk(relaxed = true)
    private val supportChatRouteFactory: CollectiblesSupportChatRouteFactory = mockk()
    private val supportChatRoute: UsedeskFeatureEntry = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler, router, supportChatRouteFactory)
    }

    @Test
    fun `GIVEN a failed pack WHEN get assistance clicked THEN the support chat opens for that pack`() = runTest {
        // Arrange
        coEvery { supportChatRouteFactory.create(WALLET_ID, failedTxId = TX_ID) } returns supportChatRoute
        val model = createModel(testScope = this)

        // Act
        model.onGetAssistanceClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.push(supportChatRoute, onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no wallet meta info WHEN get assistance clicked THEN nothing opens`() = runTest {
        // Arrange
        coEvery { supportChatRouteFactory.create(WALLET_ID, failedTxId = TX_ID) } returns null
        val model = createModel(testScope = this)

        // Act
        model.onGetAssistanceClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(any(), onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a failed pack WHEN get assistance clicked THEN get assistance screen opened is sent`() = runTest {
        // Arrange
        coEvery { supportChatRouteFactory.create(WALLET_ID, failedTxId = TX_ID) } returns null
        val model = createModel(testScope = this)

        // Act
        model.onGetAssistanceClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CollectiblesAnalyticsEvent.GetAssistanceScreenOpened(
                    source = CollectiblesAnalyticsEvent.SupportSource.FailedOpenPack,
                    type = CollectiblesAnalyticsEvent.ActivityType.PurchasePack,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the screen WHEN closed THEN it leaves for main`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.onCloseClick()

        // Assert
        verify(exactly = 1) { router.popTo(CollectiblesRoute.Main(WALLET_ID), onComplete = any()) }
        model.onDestroy()
    }

    private fun createModel(testScope: TestScope) = CollectiblesPackOpenFailedModel(
        analyticsEventHandler = analyticsEventHandler,
        paramsContainer = MutableParamsContainer(
            CollectiblesPackOpenFailedComponent.Params(userWalletId = WALLET_ID, txId = TX_ID),
        ),
        router = router,
        supportChatRouteFactory = supportChatRouteFactory,
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
    )

    private companion object {
        val WALLET_ID = UserWalletId("011")
        const val TX_ID = "0d8b5c2e-41aa"
    }
}