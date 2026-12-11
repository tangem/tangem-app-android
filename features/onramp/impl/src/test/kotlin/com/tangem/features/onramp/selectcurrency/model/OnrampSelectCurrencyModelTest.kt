package com.tangem.features.onramp.selectcurrency.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.components.fields.InputManager
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.onramp.FetchOnrampCurrenciesUseCase
import com.tangem.domain.onramp.GetOnrampCurrenciesUseCase
import com.tangem.domain.onramp.OnrampSaveDefaultCurrencyUseCase
import com.tangem.domain.onramp.model.OnrampCurrencies
import com.tangem.domain.onramp.model.OnrampCurrency
import com.tangem.domain.onramp.model.error.OnrampError
import com.tangem.domain.onramp.analytics.OnrampAnalyticsEvent
import com.tangem.features.onramp.OnrampModelTestBase
import com.tangem.features.onramp.selectcurrency.SelectCurrencyComponent
import com.tangem.features.onramp.selectcurrency.entity.CurrenciesListUM
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class OnrampSelectCurrencyModelTest : OnrampModelTestBase() {
    private val wallet: UserWallet = mockk()
    private val getCurrencies: GetOnrampCurrenciesUseCase = mockk()
    private val fetchCurrencies: FetchOnrampCurrenciesUseCase = mockk()
    private val saveCurrency: OnrampSaveDefaultCurrencyUseCase = mockk()
    private val dismiss: () -> Unit = mockk(relaxed = true)
    private val usd = OnrampCurrency("Dollar", "USD", null, 2, "$")
    private val eur = OnrampCurrency("Euro", "EUR", null, 2, "€")

    @Test
    fun `GIVEN currencies WHEN searched and selected THEN matching currency is saved before dismissal`() = runTest {
        // Arrange
        every { getCurrencies() } returns flowOf(OnrampCurrencies(listOf(usd), listOf(eur)).right())
        coEvery { fetchCurrencies(wallet) } returns Unit.right()
        coEvery { saveCurrency(eur) } returns Unit.right()
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.state.value.searchBarUM.onQueryChange("eUr")
        advanceUntilIdle()
        val content = model.state.value as CurrenciesListUM.Content
        content.sections.single().items.single().onClick()
        advanceUntilIdle()

        // Assert
        assertThat(content.sections.single().items.single().onrampCurrency).isEqualTo(eur)
        coVerifyOrder { saveCurrency(eur); dismiss() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN save fails WHEN currency selected again THEN error reported and dismiss follows successful save`() = runTest {
        // Arrange
        every { cryptoCurrency.symbol } returns "BTC"
        every { getCurrencies() } returns flowOf(OnrampCurrencies(listOf(usd), emptyList()).right())
        coEvery { fetchCurrencies(wallet) } returns Unit.right()
        coEvery { saveCurrency(usd) } returnsMany listOf(OnrampError.DomainError("offline").left(), Unit.right())
        val model = createModel()
        advanceUntilIdle()
        val item = (model.state.value as CurrenciesListUM.Content).sections.single().items.single()

        // Act
        item.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { dismiss() }
        verify(exactly = 1) { analyticsEventHandler.send(OnrampAnalyticsEvent.AppErrors("BTC", "offline")) }

        // Act
        item.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { saveCurrency(usd) }
        verify(exactly = 1) { dismiss() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN fetch error WHEN retried THEN loading state returns and fetch runs again`() = runTest {
        // Arrange
        every { getCurrencies() } returns emptyFlow()
        coEvery { fetchCurrencies(wallet) } returnsMany listOf(OnrampError.PairsNotFound.left(), Unit.right())
        val model = createModel()
        advanceUntilIdle()
        val error = model.state.value as CurrenciesListUM.Error

        // Act
        error.onRetry()
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value).isInstanceOf(CurrenciesListUM.Loading::class.java)
        coVerify(exactly = 2) { fetchCurrencies(wallet) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN loaded currencies WHEN currency clicked THEN fiat currency chosen sent with its code`() = runTest {
        // Arrange
        every { getCurrencies() } returns flowOf(OnrampCurrencies(listOf(usd), emptyList()).right())
        coEvery { fetchCurrencies(wallet) } returns Unit.right()
        coEvery { saveCurrency(usd) } returns Unit.right()
        val model = createModel()
        advanceUntilIdle()
        val item = (model.state.value as CurrenciesListUM.Content).sections.single().items.single()

        // Act
        item.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(OnrampAnalyticsEvent.FiatCurrencyChosen(currency = "USD")) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN currencies fail to load WHEN model created THEN errors event sent`() = runTest {
        // Arrange
        every { cryptoCurrency.symbol } returns "BTC"
        every { getCurrencies() } returns flowOf(OnrampError.DataError(code = "500", description = "boom").left())
        coEvery { fetchCurrencies(wallet) } returns Unit.right()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                OnrampAnalyticsEvent.Errors(
                    tokenSymbol = "BTC",
                    errorCode = "500",
                    providerName = null,
                    paymentMethod = null,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN currencies loaded WHEN model created THEN no error event sent`() = runTest {
        // Arrange
        every { getCurrencies() } returns flowOf(OnrampCurrencies(listOf(usd), emptyList()).right())
        coEvery { fetchCurrencies(wallet) } returns Unit.right()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
        model.onDestroy()
    }

    private fun TestScope.createModel() = OnrampSelectCurrencyModel(
        dispatchers = testDispatchers(),
        analyticsEventHandler = analyticsEventHandler,
        searchManager = InputManager(),
        getOnrampCurrenciesUseCase = getCurrencies,
        saveDefaultCurrencyUseCase = saveCurrency,
        fetchOnrampCurrenciesUseCase = fetchCurrencies,
        paramsContainer = MutableParamsContainer(SelectCurrencyComponent.Params(wallet, cryptoCurrency, dismiss)),
    )
}