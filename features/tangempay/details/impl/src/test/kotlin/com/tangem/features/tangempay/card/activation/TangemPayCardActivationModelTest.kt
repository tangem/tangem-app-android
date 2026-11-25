package com.tangem.features.tangempay.card.activation

import androidx.annotation.StringRes
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayImage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.model.CardActivationOrder
import com.tangem.domain.tangempay.usecase.ActivatePlasticCardUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.account.TangemPayAccountDetailsInnerRoute
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.OUTCOME_UNKNOWN_ERRORS
import com.tangem.features.tangempay.tangemPayCard
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.core.ui.R as CoreUiR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayCardActivationModelTest : TangemPayModelTestBase() {

    private val activatePlasticCard: ActivatePlasticCardUseCase = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk(relaxed = true)

    private var model: TangemPayCardActivationModel? = null

    @BeforeEach
    fun resetMocks() {
        clearMocks(analytics, router, activatePlasticCard, paymentAccountStatusFetcher, uiMessageSender)
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
    }

    @Test
    fun `GIVEN a fresh screen WHEN opened THEN the description is shown and Continue is disabled`() = runTest {
        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val state = model.state()
        assertThat(state.lastDigits).isEmpty()
        assertThat(state.isContinueEnabled).isFalse()
        assertThat(state.isHintError).isFalse()
        assertThat(state.isLoading).isFalse()
    }

    @Test
    fun `GIVEN a card with an activation image WHEN opened THEN that image is shown`() = runTest {
        // Arrange
        val card = tangemPayCard(
            images = listOf(
                TangemPayImage(type = "MAIN", url = MAIN_IMAGE_URL),
                TangemPayImage(type = "ACTIVATION", url = ACTIVATION_IMAGE_URL),
            ),
        )

        // Act
        val model = createModel(testScope = this, card = card)
        advanceUntilIdle()

        // Assert
        assertThat(model.state().cardImageUrl).isEqualTo(ACTIVATION_IMAGE_URL)
    }

    @Test
    fun `GIVEN a card without an activation image WHEN opened THEN no image is shown`() = runTest {
        // Arrange
        val card = tangemPayCard(images = listOf(TangemPayImage(type = "MAIN", url = MAIN_IMAGE_URL)))

        // Act
        val model = createModel(testScope = this, card = card)
        advanceUntilIdle()

        // Assert
        assertThat(model.state().cardImageUrl).isNull()
    }

    @Test
    fun `GIVEN non-digits and extra characters WHEN typed THEN only four digits are kept`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.state().onLastDigitsChange("8a2 5-2 9")

        // Assert
        assertThat(model.state().lastDigits).isEqualTo("8252")
        assertThat(model.state().isContinueEnabled).isTrue()
    }

    @Test
    fun `GIVEN fewer than four digits WHEN Continue clicked THEN nothing is submitted`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.state().onLastDigitsChange("825")
        model.state().onContinueClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { activatePlasticCard(any(), any(), any()) }
    }

    @Test
    fun `GIVEN the correct last digits WHEN submitted THEN the flow is closed`() = runTest {
        // Arrange
        coEvery {
            activatePlasticCard(WALLET_ID, CardActivationOrder(PRODUCT_INSTANCE_ID, "8252"), any())
        } returns Unit.right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        submit(model, "8252")
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.pop() }
    }

    @Test
    fun `GIVEN a submit in flight WHEN Continue clicked again THEN only one request is sent`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns Unit.right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.state().onLastDigitsChange("8252")
        model.state().onContinueClick()
        model.state().onContinueClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { activatePlasticCard(any(), any(), any()) }
    }

    @Test
    fun `GIVEN wrong last digits WHEN submitted THEN the error is shown and the input cleared`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns
            TangemPayApiError.CardActivationInvalidCardData.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        submit(model, "1111")
        advanceUntilIdle()

        // Assert
        val state = model.state()
        assertThat(state.isHintError).isTrue()
        assertThat(state.lastDigits).isEmpty()
        assertThat(state.isLoading).isFalse()
        assertThat(state.isContinueEnabled).isFalse()
        verify(exactly = 0) { router.pop() }
    }

    @Test
    fun `GIVEN wrong last digits repeatedly WHEN submitted THEN the screen keeps accepting attempts`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns
            TangemPayApiError.CardActivationInvalidCardData.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        repeat(times = 3) {
            submit(model, "1111")
            advanceUntilIdle()
        }

        // Assert
        assertThat(model.state().isHintError).isTrue()
        coVerify(exactly = 3) { activatePlasticCard(any(), any(), any()) }
        verify(exactly = 0) { router.pop() }
    }

    @Test
    fun `GIVEN an error shown WHEN the user types again THEN the error is cleared`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns
            TangemPayApiError.CardActivationInvalidCardData.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        submit(model, "1111")
        advanceUntilIdle()

        // Act
        model.state().onLastDigitsChange("2")

        // Assert
        assertThat(model.state().isHintError).isFalse()
        assertThat(model.state().lastDigits).isEqualTo("2")
    }

    @ParameterizedTest
    @MethodSource("provideRejectionModels")
    fun `GIVEN a rejection the screen cannot fix WHEN submitted THEN its own reason is shown`(
        testModel: RejectionModel,
    ) = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns testModel.error.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        submit(model, "8252")
        advanceUntilIdle()

        // Assert
        assertThat(lastMessageTitle()).isEqualTo(resourceReference(testModel.title))
        assertThat(model.state().isHintError).isFalse()
        assertThat(model.state().isLoading).isFalse()
        coVerify(exactly = testModel.statusRefreshes) { paymentAccountStatusFetcher.invoke(WALLET_ID) }
        verify(exactly = 0) { router.pop() }
    }

    @ParameterizedTest
    @MethodSource("provideRejectionModels")
    fun `GIVEN a rejection sheet WHEN closed THEN the navigation that rejection owes is performed`(
        testModel: RejectionModel,
    ) = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns testModel.error.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        submit(model, "8252")
        advanceUntilIdle()

        // Act
        closeLastMessage()

        // Assert
        verify(exactly = testModel.pops) { router.pop() }
        verify(exactly = testModel.accountPops) {
            router.popTo(TangemPayAccountDetailsInnerRoute.AccountDetails)
        }
    }

    internal data class RejectionModel(
        val error: TangemPayApiError,
        @StringRes val title: Int,
        val statusRefreshes: Int = 0,
        val pops: Int = 1,
        val accountPops: Int = 0,
    )

    private fun provideRejectionModels() = listOf(
        RejectionModel(
            error = TangemPayApiError.CardActivationCardNotPhysical,
            title = R.string.tangempay_card_activation_error_not_physical,
            pops = 0,
            accountPops = 1,
        ),
        RejectionModel(
            error = TangemPayApiError.CardActivationCardAlreadyActive,
            title = R.string.tangempay_card_activation_error_already_active,
            statusRefreshes = 1,
        ),
        RejectionModel(
            error = TangemPayApiError.CardActivationCardNotReadyForActivation,
            title = R.string.tangempay_card_activation_error_not_ready,
        ),
        RejectionModel(
            error = TangemPayApiError.CardActivationActiveOrderExists,
            title = R.string.tangempay_card_activation_error_in_progress,
            statusRefreshes = 1,
        ),
    )

    @Test
    fun `GIVEN an unexpected failure WHEN submitted THEN a generic sheet is shown and the input stays filled`() =
        runTest {
            // Arrange
            coEvery { activatePlasticCard(any(), any(), any()) } returns TangemPayApiError.ServerUnavailable.left()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            submit(model, "8252")
            advanceUntilIdle()

            // Assert
            val state = model.state()
            assertThat(state.isLoading).isFalse()
            assertThat(state.isHintError).isFalse()
            assertThat(state.lastDigits).isEqualTo("8252")
            assertThat(lastMessageTitle()).isEqualTo(resourceReference(CoreUiR.string.common_something_went_wrong))
            verify(exactly = 0) { router.pop() }
        }

    @ParameterizedTest
    @MethodSource("provideStatusRefreshingRejections")
    fun `GIVEN a rejection that refreshes the account WHEN the refresh runs THEN the screen stays busy`(
        error: TangemPayApiError,
    ) = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns error.left()
        coEvery { paymentAccountStatusFetcher.invoke(WALLET_ID) } coAnswers { awaitCancellation() }
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        submit(model, "8252")
        advanceUntilIdle()

        // Assert
        assertThat(model.state().isLoading).isTrue()
        verify(exactly = 0) { uiMessageSender.send(any()) }
    }

    private fun provideStatusRefreshingRejections() = listOf(
        TangemPayApiError.CardActivationCardAlreadyActive,
        TangemPayApiError.CardActivationActiveOrderExists,
    )

    @ParameterizedTest
    @MethodSource("provideIdleHintModels")
    fun `GIVEN redesign flag WHEN model created THEN idle hint matches layout`(testModel: IdleHintModel) = runTest {
        // Act
        val model = createModel(testScope = this, isRedesigned = testModel.isRedesigned)
        advanceUntilIdle()

        // Assert
        assertThat(model.state().hint).isEqualTo(testModel.expectedHint)
    }

    @ParameterizedTest
    @MethodSource("provideIdleHintModels")
    fun `GIVEN redesign flag and an error shown WHEN the user types again THEN idle hint matches layout`(
        testModel: IdleHintModel,
    ) = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns
            TangemPayApiError.CardActivationInvalidCardData.left()
        val model = createModel(testScope = this, isRedesigned = testModel.isRedesigned)
        advanceUntilIdle()
        submit(model, "1111")
        advanceUntilIdle()

        // Act
        model.state().onLastDigitsChange("2")

        // Assert
        assertThat(model.state().hint).isEqualTo(testModel.expectedHint)
    }

    @ParameterizedTest
    @MethodSource("provideIdleHintModels")
    fun `GIVEN redesign flag and a rejection shown in a sheet WHEN submitted THEN idle hint matches layout`(
        testModel: IdleHintModel,
    ) = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns TangemPayApiError.ServerUnavailable.left()
        val model = createModel(testScope = this, isRedesigned = testModel.isRedesigned)
        advanceUntilIdle()

        // Act
        submit(model, "8252")
        advanceUntilIdle()

        // Assert
        assertThat(model.state().hint).isEqualTo(testModel.expectedHint)
    }

    private fun provideIdleHintModels() = listOf(
        IdleHintModel(
            isRedesigned = true,
            expectedHint = resourceReference(R.string.tangempay_activate_card_description),
        ),
        IdleHintModel(
            isRedesigned = false,
            expectedHint = resourceReference(R.string.tangempay_card_activation_description),
        ),
    )

    internal data class IdleHintModel(val isRedesigned: Boolean, val expectedHint: TextReference)

    @Test
    fun `GIVEN a rejection shown in a sheet WHEN submitted THEN the hint returns to the description`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns TangemPayApiError.ServerUnavailable.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        submit(model, "8252")
        advanceUntilIdle()

        // Assert
        assertThat(model.state().hint).isEqualTo(resourceReference(R.string.tangempay_card_activation_description))
    }

    @Test
    fun `GIVEN a submit in flight WHEN state observed THEN Continue stays enabled and shows the loader`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } coAnswers { awaitCancellation() }
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        submit(model, "8252")
        advanceUntilIdle()

        // Assert
        val state = model.state()
        assertThat(state.isLoading).isTrue()
        assertThat(state.isContinueEnabled).isTrue()
    }

    @Test
    fun `GIVEN a submit in flight WHEN digits typed THEN the input is not editable`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } coAnswers { awaitCancellation() }
        val model = createModel(testScope = this)
        advanceUntilIdle()
        submit(model, "8252")
        advanceUntilIdle()

        // Act
        model.state().onLastDigitsChange("1")

        // Assert
        assertThat(model.state().lastDigits).isEqualTo("8252")
        assertThat(model.state().isLoading).isTrue()
    }

    private fun submit(model: TangemPayCardActivationModel, lastDigits: String) {
        model.state().onLastDigitsChange(lastDigits)
        model.state().onContinueClick()
    }

    private fun TangemPayCardActivationModel.state() = uiState.value

    @Test
    fun `GIVEN the activation screen WHEN the model is created THEN the screen opened event is sent`() = runTest {
        // Act
        createModel(testScope = this)

        // Assert
        verify(exactly = 1) {
            analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardActivationScreenOpened>())
        }
    }

    @Test
    fun `GIVEN a partial input WHEN the fourth digit is typed THEN the digits entered event is sent once`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onLastDigitsChange("1")
        model.uiState.value.onLastDigitsChange("12")
        model.uiState.value.onLastDigitsChange("123")
        model.uiState.value.onLastDigitsChange("1234")

        // Assert
        verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardLast4DigitsEntered>()) }
    }

    @Test
    fun `GIVEN four digits entered WHEN more characters are typed THEN the digits entered event is not repeated`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            model.uiState.value.onLastDigitsChange("1234")

            // Act
            model.uiState.value.onLastDigitsChange("12345")
            model.uiState.value.onLastDigitsChange("1234a")

            // Assert
            verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardLast4DigitsEntered>()) }
        }

    @Test
    fun `GIVEN the correct last digits WHEN submitted THEN continue clicked and success events are sent`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns Unit.right()
        val model = createModel(testScope = this)
        model.uiState.value.onLastDigitsChange("1234")

        // Act
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.ActivationContinueClicked>()) }
        verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardActivationSuccess>()) }
    }

    @ParameterizedTest
    @MethodSource(OUTCOME_UNKNOWN_ERRORS)
    fun `GIVEN outcome unknown WHEN the same digits are submitted again THEN the same key is reused`(
        error: TangemPayApiError,
    ) = runTest {
        // Arrange
        val idempotencyKeys = mutableListOf<String>()
        coEvery { activatePlasticCard(any(), any(), capture(idempotencyKeys)) } returns error.left()
        val model = createModel(testScope = this)
        model.uiState.value.onLastDigitsChange("1234")
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Act
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        assertThat(idempotencyKeys).hasSize(2)
        assertThat(idempotencyKeys.toSet()).hasSize(1)
    }

    @Test
    fun `GIVEN outcome unknown WHEN digits changed THEN a new idempotency key is used`() = runTest {
        // Arrange
        val idempotencyKeys = mutableListOf<String>()
        coEvery { activatePlasticCard(any(), any(), capture(idempotencyKeys)) } returns
            TangemPayApiError.ServerUnavailable.left()
        val model = createModel(testScope = this)
        model.uiState.value.onLastDigitsChange("1234")
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Act
        model.uiState.value.onLastDigitsChange("5678")
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        assertThat(idempotencyKeys).hasSize(2)
        assertThat(idempotencyKeys.toSet()).hasSize(2)
    }

    @Test
    fun `GIVEN outcome unknown WHEN the digits are edited and restored THEN a new idempotency key is used`() = runTest {
        // Arrange
        val idempotencyKeys = mutableListOf<String>()
        coEvery { activatePlasticCard(any(), any(), capture(idempotencyKeys)) } returns
            TangemPayApiError.ServerUnavailable.left()
        val model = createModel(testScope = this)
        model.uiState.value.onLastDigitsChange("1234")
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Act
        model.uiState.value.onLastDigitsChange("123")
        model.uiState.value.onLastDigitsChange("1234")
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        assertThat(idempotencyKeys).hasSize(2)
        assertThat(idempotencyKeys.toSet()).hasSize(2)
    }

    @ParameterizedTest
    @MethodSource("provideDefinitiveErrors")
    fun `GIVEN a definitive error WHEN the same digits are submitted again THEN a new idempotency key is used`(
        error: TangemPayApiError,
    ) = runTest {
        // Arrange
        val idempotencyKeys = mutableListOf<String>()
        coEvery { activatePlasticCard(any(), any(), capture(idempotencyKeys)) } returns error.left()
        val model = createModel(testScope = this)
        submit(model, "1234")
        advanceUntilIdle()

        // Act
        submit(model, "1234")
        advanceUntilIdle()

        // Assert
        assertThat(idempotencyKeys).hasSize(2)
        assertThat(idempotencyKeys.toSet()).hasSize(2)
    }

    private fun provideDefinitiveErrors() = provideRejectionModels().map { it.error } + listOf(
        TangemPayApiError.CardActivationInvalidCardData,
        TangemPayApiError.Unknown(errorCode = 104000429),
        TangemPayApiError.CustomerIsBlocked,
        TangemPayApiError.Unspecified,
    )

    @Test
    fun `GIVEN wrong last digits WHEN submitted THEN the validation error event is sent and no success`() = runTest {
        // Arrange
        coEvery { activatePlasticCard(any(), any(), any()) } returns
            TangemPayApiError.CardActivationInvalidCardData.left()
        val model = createModel(testScope = this)
        model.uiState.value.onLastDigitsChange("1234")

        // Act
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.Last4DigitsValidationErrorShowed>())
        }
        verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.CardActivationSuccess>()) }
    }

    @Test
    fun `GIVEN fewer than four digits WHEN Continue clicked THEN no continue clicked event is sent`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.uiState.value.onLastDigitsChange("123")

        // Act
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents.Plastic.ActivationContinueClicked>()) }
    }

    private fun createModel(
        testScope: TestScope,
        card: TangemPayCard = tangemPayCard(id = CARD_ID, productInstanceId = PRODUCT_INSTANCE_ID),
        isRedesigned: Boolean = false,
    ) = TangemPayCardActivationModel(
        paramsContainer = MutableParamsContainer(
            TangemPayCardActivationComponent.Params(card = card, userWalletId = WALLET_ID, isRedesigned = isRedesigned),
        ),
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        analytics = analytics,
        router = router,
        activatePlasticCardUseCase = activatePlasticCard,
        paymentAccountStatusFetcher = paymentAccountStatusFetcher,
        uiMessageSender = uiMessageSender,
    ).also { model = it }

    private companion object {
        val WALLET_ID = UserWalletId("1234567890ABCDEF")
        const val CARD_ID = "card-1"
        const val PRODUCT_INSTANCE_ID = "pi-1"
        const val MAIN_IMAGE_URL = "https://tangem.com/card-main.png"
        const val ACTIVATION_IMAGE_URL = "https://tangem.com/card-activation.png"
    }
}