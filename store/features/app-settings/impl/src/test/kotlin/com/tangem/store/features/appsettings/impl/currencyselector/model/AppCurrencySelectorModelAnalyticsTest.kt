package com.tangem.store.features.appsettings.impl.currencyselector.model

import arrow.core.left
import arrow.core.right
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.appcurrency.GetAvailableCurrenciesUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.SelectAppCurrencyUseCase
import com.tangem.store.features.appsettings.impl.analytics.AppSettingsAnalyticsEvent
import com.tangem.store.features.appsettings.impl.currencyselector.AppCurrencySelectorState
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

internal class AppCurrencySelectorModelAnalyticsTest {

    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk(relaxed = true)
    private val getAvailableCurrenciesUseCase: GetAvailableCurrenciesUseCase = mockk(relaxed = true)
    private val selectAppCurrencyUseCase: SelectAppCurrencyUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val currency = AppCurrencySelectorState.Currency(id = "USD", name = "US Dollar (USD) — $")

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            getSelectedAppCurrencyUseCase,
            getAvailableCurrenciesUseCase,
            selectAppCurrencyUseCase,
            router,
            analyticsEventHandler,
        )
    }

    @Test
    fun `GIVEN currency selected successfully WHEN currency clicked THEN main currency changed event sent`() = runTest {
        // Arrange
        coEvery { selectAppCurrencyUseCase("USD") } returns Unit.right()
        val model = createModel()

        // Act
        model.onCurrencyClick(currency)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                AppSettingsAnalyticsEvent.MainCurrencyChanged(currencyType = "US Dollar (USD) — $"),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN currency selection fails WHEN currency clicked THEN nothing sent`() = runTest {
        // Arrange
        coEvery { selectAppCurrencyUseCase("USD") } returns IllegalStateException().left()
        val model = createModel()

        // Act
        model.onCurrencyClick(currency)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
        model.onDestroy()
    }

    private fun TestScope.createModel() = AppCurrencySelectorModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
        getAvailableCurrenciesUseCase = getAvailableCurrenciesUseCase,
        selectAppCurrencyUseCase = selectAppCurrencyUseCase,
        router = router,
        analyticsEventHandler = analyticsEventHandler,
    )
}