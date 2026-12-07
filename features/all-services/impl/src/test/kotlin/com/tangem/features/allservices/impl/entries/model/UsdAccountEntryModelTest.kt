package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.tangempay.components.TangemPayAllServicesItem
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class UsdAccountEntryModelTest {

    private val router: Router = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(router, analyticsEventHandler)
    }

    @Test
    fun `GIVEN the USD account row WHEN clicked THEN item click sent and Pay onboarding opens from All Services`() =
        runTest {
            // Arrange
            val model = UsdAccountEntryModel(
                dispatchers = createTestingCoroutineDispatcherProvider(),
                router = router,
                analyticsSender = AllServicesAnalyticsSender(
                    analyticsEventHandler = analyticsEventHandler,
                    signInAnalyticsEvents = mockk(),
                ),
            )

            // Act
            model.onClick()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    AllServicesAnalyticsEvent.ItemClicked(AllServicesAnalyticsEvent.Item.UsdAccount),
                )
            }
            verify(exactly = 1) {
                router.replaceCurrent(
                    TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
                        mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.FromAllServices(
                            item = TangemPayAllServicesItem.USD_ACCOUNT,
                        ),
                    ),
                )
            }
            model.onDestroy()
        }
}