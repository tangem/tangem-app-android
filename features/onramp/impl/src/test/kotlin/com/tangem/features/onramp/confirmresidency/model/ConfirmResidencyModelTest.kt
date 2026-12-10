package com.tangem.features.onramp.confirmresidency.model

import arrow.core.right
import arrow.core.left
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.domain.onramp.OnrampSaveDefaultCountryUseCase
import com.tangem.domain.onramp.model.OnrampCountry
import com.tangem.domain.onramp.model.error.OnrampError
import com.tangem.domain.onramp.analytics.OnrampAnalyticsEvent
import com.tangem.features.onramp.OnrampModelTestBase
import com.tangem.features.onramp.confirmresidency.ConfirmResidencyComponent
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.verify
import io.mockk.every
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class ConfirmResidencyModelTest : OnrampModelTestBase() {

    @Test
    fun `GIVEN save fails WHEN confirmation retried THEN error reported and only successful save dismisses`() = runTest {
        // Arrange
        val country = country(isAvailable = true)
        val onDismiss: () -> Unit = io.mockk.mockk(relaxed = true)
        val saveCountry = io.mockk.mockk<OnrampSaveDefaultCountryUseCase>()
        every { cryptoCurrency.symbol } returns "BTC"
        coEvery { saveCountry(country) } returnsMany listOf(OnrampError.DomainError("offline").left(), Unit.right())
        val model = createModel(country, saveCountry, onDismiss)

        // Act
        model.state.value.primaryButtonConfig.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { onDismiss() }
        verify(exactly = 1) { analyticsEventHandler.send(OnrampAnalyticsEvent.AppErrors("BTC", "offline")) }

        // Act
        model.state.value.primaryButtonConfig.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { saveCountry(country) }
        verify(exactly = 1) { onDismiss() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN supported country WHEN confirm clicked THEN country is saved and sheet dismissed`() = runTest {
        // Arrange
        val country = country(isAvailable = true)
        val onDismiss: () -> Unit = io.mockk.mockk(relaxed = true)
        val saveCountry = io.mockk.mockk<OnrampSaveDefaultCountryUseCase>()
        coEvery { saveCountry(country) } returns Unit.right()
        val model = createModel(country, saveCountry, onDismiss)

        // Act
        model.state.value.primaryButtonConfig.onClick()
        advanceUntilIdle()

        // Assert
        coVerify { saveCountry(country) }
        verify { onDismiss() }
        assertThat(model.state.value.isCountrySupported).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN unsupported country WHEN close clicked THEN router pops without saving`() = runTest {
        // Arrange
        val country = country(isAvailable = false)
        val saveCountry = io.mockk.mockk<OnrampSaveDefaultCountryUseCase>()
        val model = createModel(country, saveCountry, io.mockk.mockk(relaxed = true))

        // Act
        model.state.value.primaryButtonConfig.onClick()
        advanceUntilIdle()

        // Assert
        verify { router.pop() }
        coVerify(exactly = 0) { saveCountry(any()) }
        assertThat(model.state.value.isCountrySupported).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN country WHEN model created THEN residence confirm screen opened sent`() = runTest {
        // Act
        val model = createModel(country(isAvailable = true), io.mockk.mockk(), io.mockk.mockk(relaxed = true))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(OnrampAnalyticsEvent.ResidenceConfirmScreenOpened(residence = "Sweden"))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN supported country WHEN confirm clicked THEN residence confirm sent`() = runTest {
        // Arrange
        val country = country(isAvailable = true)
        val saveCountry = io.mockk.mockk<OnrampSaveDefaultCountryUseCase>()
        coEvery { saveCountry(country) } returns Unit.right()
        val model = createModel(country, saveCountry, io.mockk.mockk(relaxed = true))

        // Act
        model.state.value.primaryButtonConfig.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(OnrampAnalyticsEvent.OnResidenceConfirm(residence = "Sweden")) }
        verify(exactly = 0) { analyticsEventHandler.send(OnrampAnalyticsEvent.CloseOnramp()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN unsupported country WHEN close clicked THEN close onramp sent instead of confirm`() = runTest {
        // Arrange
        val model = createModel(country(isAvailable = false), io.mockk.mockk(), io.mockk.mockk(relaxed = true))

        // Act
        model.state.value.primaryButtonConfig.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(OnrampAnalyticsEvent.CloseOnramp()) }
        verify(exactly = 0) { analyticsEventHandler.send(ofType<OnrampAnalyticsEvent.OnResidenceConfirm>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN residency sheet WHEN change clicked THEN residence change sent`() = runTest {
        // Arrange
        val model = createModel(country(isAvailable = true), io.mockk.mockk(), io.mockk.mockk(relaxed = true))

        // Act
        model.state.value.secondaryButtonConfig.onClick()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(OnrampAnalyticsEvent.OnResidenceChange()) }
        model.onDestroy()
    }

    private fun kotlinx.coroutines.test.TestScope.createModel(
        country: OnrampCountry,
        saveCountry: OnrampSaveDefaultCountryUseCase,
        onDismiss: () -> Unit,
    ) = ConfirmResidencyModel(
        dispatchers = testDispatchers(),
        analyticsEventHandler = analyticsEventHandler,
        router = router,
        saveDefaultCountryUseCase = saveCountry,
        paramsContainer = MutableParamsContainer(
            ConfirmResidencyComponent.Params(
                userWalletId = userWalletId,
                cryptoCurrency = cryptoCurrency,
                country = country,
                onDismiss = onDismiss,
            ),
        ),
    )

    private fun country(isAvailable: Boolean) = OnrampCountry(
        id = "se",
        name = "Sweden",
        code = "SE",
        image = "flag",
        alpha3 = "SWE",
        continent = "Europe",
        defaultCurrency = com.tangem.domain.onramp.model.OnrampCurrency("Euro", "EUR", null, 2, "€"),
        isOnrampAvailable = isAvailable,
    )
}