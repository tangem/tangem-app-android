package com.tangem.features.allservices.impl.entries.model

import com.tangem.common.routing.AppRoute
import com.tangem.core.decompose.navigation.Router
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class PaymentCardEntryModelTest {

    private val router: Router = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(router)
    }

    @Test
    fun `GIVEN the payment card row WHEN clicked THEN Pay onboarding opens from All Services`() =
        runTest {
            // Arrange
            val model = PaymentCardEntryModel(
                dispatchers = createTestingCoroutineDispatcherProvider(),
                router = router,
            )

            // Act
            model.onClick()

            // Assert
            verify(exactly = 1) {
                router.push(AppRoute.TangemPayOnboarding(mode = AppRoute.TangemPayOnboarding.Mode.FromAllServices))
            }
            model.onDestroy()
        }
}