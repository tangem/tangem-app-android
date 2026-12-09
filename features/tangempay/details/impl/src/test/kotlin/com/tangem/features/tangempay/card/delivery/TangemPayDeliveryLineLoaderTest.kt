package com.tangem.features.tangempay.card.delivery

import app.cash.turbine.test
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.usecase.GetPlasticCardDeliveryDatesUseCase
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.tangemPayCard
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.joda.time.LocalDate
import org.joda.time.format.DateTimeFormat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale

internal class TangemPayDeliveryLineLoaderTest {

    private val getPlasticCardDeliveryDatesUseCase: GetPlasticCardDeliveryDatesUseCase = mockk()
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()
    private val textLocaleResolver: TangemPayDeliveryTextLocaleResolver = mockk()

    private val loader = TangemPayDeliveryLineLoader(
        getPlasticCardDeliveryDatesUseCase = getPlasticCardDeliveryDatesUseCase,
        tangemPayFeatureToggles = tangemPayFeatureToggles,
        textLocaleResolver = textLocaleResolver,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(getPlasticCardDeliveryDatesUseCase, tangemPayFeatureToggles, textLocaleResolver)
        every { tangemPayFeatureToggles.isPlasticDeliveryDateEnabled } returns true
        every { textLocaleResolver.localeOf(R.string.tangempay_card_delivery_expected_date) } returns Locale.US
        mockkObject(DateTimeFormatters)
        every { DateTimeFormatters.getBestFormatterBySkeleton(any(), any()) } answers {
            DateTimeFormat.forPattern(firstArg<String>()).withLocale(secondArg<Locale>())
        }
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(DateTimeFormatters)
    }

    @Test
    fun `GIVEN no status yet WHEN observe THEN emits empty lines`() = runTest {
        // Act & Assert
        loader.observe(emptyFlow()).test {
            assertThat(awaitItem()).isEmpty()
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN toggle disabled WHEN observe THEN emits empty lines without lookup`() = runTest {
        // Arrange
        every { tangemPayFeatureToggles.isPlasticDeliveryDateEnabled } returns false

        // Act & Assert
        loader.observe(flowOf(status(DELIVERING_CARD))).test {
            assertThat(awaitItem()).isEmpty()
            awaitComplete()
        }
        coVerify(exactly = 0) { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN cached status WHEN observe THEN no lookup`() = runTest {
        // Act & Assert
        loader.observe(flowOf(status(DELIVERING_CARD, source = StatusSource.CACHE))).test {
            assertThat(awaitItem()).isEmpty()
            awaitComplete()
        }
        coVerify(exactly = 0) { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN not loaded status WHEN observe THEN no lookup`() = runTest {
        // Arrange
        val status = AccountStatus.Payment(
            account = Account.Payment(USER_WALLET_ID),
            value = PaymentAccountStatusValue.Error.Unavailable,
        )

        // Act & Assert
        loader.observe(flowOf(status)).test {
            assertThat(awaitItem()).isEmpty()
            awaitComplete()
        }
        coVerify(exactly = 0) { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN no issued delivering card WHEN observe THEN emits empty lines without lookup`() = runTest {
        // Arrange
        val activeCard = tangemPayCard(id = "active", state = TangemPayCardState.Active)
        val placeholder = tangemPayCard(id = "placeholder", state = TangemPayCardState.Delivering, isPlaceholder = true)

        // Act & Assert
        loader.observe(flowOf(status(activeCard, placeholder))).test {
            assertThat(awaitItem()).isEmpty()
            assertThat(awaitItem()).isEmpty()
            awaitComplete()
        }
        coVerify(exactly = 0) { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN order date WHEN observe THEN emits expected date line in the language of its text`() = runTest {
        // Arrange
        val today = LocalDate.now()
        coEvery {
            getPlasticCardDeliveryDatesUseCase(USER_WALLET_ID, listOf(DELIVERING_CARD), any())
        } returns mapOf(DELIVERING_CARD.id to today).right()
        every { textLocaleResolver.localeOf(R.string.tangempay_card_delivery_expected_date) } returns Locale.GERMAN
        val formattedDate = DateTimeFormat.forPattern("MMM d").withLocale(Locale.GERMAN).print(today)
            .replace(' ', '\u00A0')

        // Act & Assert
        loader.observe(flowOf(status(DELIVERING_CARD))).test {
            assertThat(awaitItem()).isEmpty()
            assertThat(awaitItem()).isEqualTo(
                mapOf(
                    DELIVERING_CARD.id to resourceReference(
                        id = R.string.tangempay_card_delivery_expected_date,
                        formatArgs = wrappedList(formattedDate),
                    ),
                ),
            )
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN no order date WHEN observe THEN emits usual time line`() = runTest {
        // Arrange
        coEvery { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) } returns
            mapOf(DELIVERING_CARD.id to null).right()

        // Act & Assert
        loader.observe(flowOf(status(DELIVERING_CARD))).test {
            assertThat(awaitItem()).isEmpty()
            assertThat(awaitItem()).isEqualTo(mapOf(DELIVERING_CARD.id to USUAL_TIME_LINE))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN lookup error WHEN observe THEN emits usual time line`() = runTest {
        // Arrange
        coEvery { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) } returns
            TangemPayApiError.ServerUnavailable.left()

        // Act & Assert
        loader.observe(flowOf(status(DELIVERING_CARD))).test {
            assertThat(awaitItem()).isEmpty()
            assertThat(awaitItem()).isEqualTo(mapOf(DELIVERING_CARD.id to USUAL_TIME_LINE))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN lookup in flight WHEN observe THEN empty lines are emitted before the result`() = runTest {
        // Arrange
        val lookup = CompletableDeferred<Unit>()
        coEvery { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) } coAnswers {
            lookup.await()
            mapOf(DELIVERING_CARD.id to null).right()
        }

        // Act & Assert
        loader.observe(flowOf(status(DELIVERING_CARD))).test {
            assertThat(awaitItem()).isEmpty()
            expectNoEvents()
            lookup.complete(Unit)
            assertThat(awaitItem()).isEqualTo(mapOf(DELIVERING_CARD.id to USUAL_TIME_LINE))
            awaitComplete()
        }
    }

    @Test
    fun `GIVEN lookup succeeded WHEN same cards emitted again THEN no new lookup`() = runTest {
        // Arrange
        val statuses = MutableSharedFlow<AccountStatus.Payment>(replay = 1)
        coEvery { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) } returns
            mapOf(DELIVERING_CARD.id to null).right()

        // Act & Assert
        loader.observe(statuses).test {
            assertThat(awaitItem()).isEmpty()
            statuses.emit(status(DELIVERING_CARD))
            assertThat(awaitItem()).isEqualTo(mapOf(DELIVERING_CARD.id to USUAL_TIME_LINE))
            statuses.emit(status(DELIVERING_CARD.copy(lastDigits = "9999")))
            expectNoEvents()
        }
        coVerify(exactly = 1) { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN lookup failed WHEN same cards emitted again THEN lookup is repeated`() = runTest {
        // Arrange
        val statuses = MutableSharedFlow<AccountStatus.Payment>(replay = 1)
        coEvery { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) } returnsMany listOf(
            TangemPayApiError.ServerUnavailable.left(),
            mapOf(DELIVERING_CARD.id to null).right(),
        )

        // Act & Assert
        loader.observe(statuses).test {
            assertThat(awaitItem()).isEmpty()
            statuses.emit(status(DELIVERING_CARD))
            assertThat(awaitItem()).isEqualTo(mapOf(DELIVERING_CARD.id to USUAL_TIME_LINE))
            statuses.emit(status(DELIVERING_CARD))
            assertThat(awaitItem()).isEqualTo(mapOf(DELIVERING_CARD.id to USUAL_TIME_LINE))
        }
        coVerify(exactly = 2) { getPlasticCardDeliveryDatesUseCase(any(), any(), any()) }
    }

    private fun status(
        vararg cards: TangemPayCard,
        source: StatusSource = StatusSource.ACTUAL,
    ): AccountStatus.Payment {
        val loaded: PaymentAccountStatusValue.Loaded = mockk {
            every { this@mockk.source } returns source
            every { this@mockk.cards } returns cards.toList()
        }
        return AccountStatus.Payment(account = Account.Payment(USER_WALLET_ID), value = loaded)
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("aabbcc")
        val DELIVERING_CARD = tangemPayCard(id = "delivering", state = TangemPayCardState.Delivering)
        val USUAL_TIME_LINE = resourceReference(R.string.tangempay_card_delivery_usual_time)
    }
}