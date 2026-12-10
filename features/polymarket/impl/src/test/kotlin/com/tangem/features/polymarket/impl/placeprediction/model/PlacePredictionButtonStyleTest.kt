package com.tangem.features.polymarket.impl.placeprediction.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PredictionOrderSessionKeyWindow
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Duration

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PlacePredictionButtonStyleTest : PlacePredictionModelTestBase() {

    private val uiState = MutableStateFlow(PlacePredictionUM.initial(side = PredictionOrderSide.BUY))

    @BeforeEach
    fun enableSessionKeys() {
        uiState.value = PlacePredictionUM.initial(side = PredictionOrderSide.BUY)
        every { featureToggles.isPolymarketFastOrdersEnabled } returns true
    }

    @Test
    fun `GIVEN an open signing window WHEN the session key is checked THEN the plain style comes with the prepared signing`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val buttonStyle = createButtonStyle()

            // Act
            buttonStyle.checkSessionKey()
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(buttonStyle.sessionKeySigning).isSameInstanceAs(PREPARED_SIGNING)
        }

    @Test
    fun `GIVEN a signing window without a prepared signing WHEN the session key is checked THEN the plain style comes without a prepared signing`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = PredictionOrderSessionKeyWindow(window = SIGNING_WINDOW.window, prepared = null)
            val buttonStyle = createButtonStyle()

            // Act
            buttonStyle.checkSessionKey()
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(buttonStyle.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN a window without a prepared signing WHEN the prepared one follows THEN the style stays plain and the prepared signing is kept`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = PredictionOrderSessionKeyWindow(window = SIGNING_WINDOW.window, prepared = null)
            val buttonStyle = createButtonStyle()
            buttonStyle.checkSessionKey()
            runCurrent()
            val styleBeforePrepared = uiState.value.placeButtonStyle
            val signingBeforePrepared = buttonStyle.sessionKeySigning

            // Act
            sessionKeyWindow.value = SIGNING_WINDOW
            runCurrent()

            // Assert
            assertThat(styleBeforePrepared).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(signingBeforePrepared).isNull()
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(buttonStyle.sessionKeySigning).isSameInstanceAs(PREPARED_SIGNING)
        }

    @Test
    fun `GIVEN a prepared signing WHEN a window without a prepared signing follows THEN the style stays plain and the prepared signing is cleared`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val buttonStyle = createButtonStyle()
            buttonStyle.checkSessionKey()
            runCurrent()
            val signingBeforeUnprepared = buttonStyle.sessionKeySigning

            // Act
            sessionKeyWindow.value = PredictionOrderSessionKeyWindow(window = SIGNING_WINDOW.window, prepared = null)
            runCurrent()

            // Assert
            assertThat(signingBeforeUnprepared).isSameInstanceAs(PREPARED_SIGNING)
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(buttonStyle.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN a prepared signing WHEN another prepared signing follows THEN the new one is kept`() = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val buttonStyle = createButtonStyle()
        buttonStyle.checkSessionKey()
        runCurrent()
        val newPrepared = PREPARED_SIGNING.copy(validUntil = PREPARED_SIGNING.validUntil + Duration.ofMinutes(1))

        // Act
        sessionKeyWindow.value = PredictionOrderSessionKeyWindow(window = SIGNING_WINDOW.window, prepared = newPrepared)
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
        assertThat(buttonStyle.sessionKeySigning).isSameInstanceAs(newPrepared)
    }

    @Test
    fun `GIVEN a prepared signing WHEN the session key is re-checked THEN no prepared signing is held before the new lookup emits`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val buttonStyle = createButtonStyle()
            buttonStyle.checkSessionKey()
            runCurrent()
            val signingBeforeRecheck = buttonStyle.sessionKeySigning

            // Act
            buttonStyle.checkSessionKey()
            val signingBeforeNewEmission = buttonStyle.sessionKeySigning

            // Assert
            assertThat(signingBeforeRecheck).isSameInstanceAs(PREPARED_SIGNING)
            assertThat(signingBeforeNewEmission).isNull()
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a prepared signing WHEN the session style is dropped THEN the prepared signing is cleared`(
        model: InvalidationModel,
    ) = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val buttonStyle = createButtonStyle()
        buttonStyle.checkSessionKey()
        runCurrent()
        val signingBeforeInvalidation = buttonStyle.sessionKeySigning

        // Act
        model.invalidate(this, buttonStyle)

        // Assert
        assertThat(signingBeforeInvalidation).isSameInstanceAs(PREPARED_SIGNING)
        assertThat(buttonStyle.sessionKeySigning).isNull()
    }

    @Test
    fun `GIVEN a prepared signing was cleared WHEN the signing window reopens THEN the new prepared signing is kept`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val buttonStyle = createButtonStyle()
            buttonStyle.checkSessionKey()
            runCurrent()
            buttonStyle.onSessionKeyLost()

            // Act
            sessionKeyWindow.value = null
            runCurrent()
            sessionKeyWindow.value = SIGNING_WINDOW
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(buttonStyle.sessionKeySigning).isSameInstanceAs(PREPARED_SIGNING)
        }

    @Test
    fun `GIVEN a prepared signing WHEN fast orders are turned off and the session key is checked THEN the owner style comes without a prepared signing`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val buttonStyle = createButtonStyle()
            buttonStyle.checkSessionKey()
            runCurrent()
            val signingBeforeToggleOff = buttonStyle.sessionKeySigning
            every { featureToggles.isPolymarketFastOrdersEnabled } returns false

            // Act
            buttonStyle.checkSessionKey()
            runCurrent()

            // Assert
            assertThat(signingBeforeToggleOff).isSameInstanceAs(PREPARED_SIGNING)
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
            assertThat(buttonStyle.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN a prepared signing WHEN the placement fails THEN it is dropped until a new prepared signing is emitted`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val buttonStyle = createButtonStyle()
            buttonStyle.checkSessionKey()
            runCurrent()
            val newPrepared = PREPARED_SIGNING.copy(validUntil = PREPARED_SIGNING.validUntil + Duration.ofMinutes(1))

            // Act
            buttonStyle.onPlacementFailed()
            val signingAfterFailure = buttonStyle.sessionKeySigning
            sessionKeyWindow.value = PredictionOrderSessionKeyWindow(
                window = SIGNING_WINDOW.window,
                prepared = newPrepared,
            )
            runCurrent()

            // Assert
            assertThat(signingAfterFailure).isNull()
            assertThat(buttonStyle.sessionKeySigning).isSameInstanceAs(newPrepared)
        }

    @Test
    fun `GIVEN checks stopped WHEN a placement fails late THEN nothing is re-observed and no prepared signing is stored`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val buttonStyle = createButtonStyle()
            buttonStyle.checkSessionKey()
            runCurrent()
            buttonStyle.stopSessionKeyChecks()

            // Act
            buttonStyle.onPlacementFailed()
            runCurrent()

            // Assert
            assertThat(buttonStyle.sessionKeySigning).isNull()
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(uiState.value.isSignerKnown).isTrue()
            verify(exactly = 1) { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) }
        }

    private fun provideTestModels() = listOf(
        InvalidationModel(case = "the signing window expires") {
            advanceTimeBy(delayTimeMillis = SIGNING_WINDOW.window.toMillis() + 1)
        },
        InvalidationModel(case = "no signing window is emitted") {
            sessionKeyWindow.value = null
            runCurrent()
        },
        InvalidationModel(case = "the session key is lost") { buttonStyle -> buttonStyle.onSessionKeyLost() },
        InvalidationModel(case = "the checks stop") { buttonStyle -> buttonStyle.stopSessionKeyChecks() },
    )

    private fun TestScope.createButtonStyle(): PlacePredictionButtonStyle =
        createButtonStyleFactory(dispatchers = createTestingCoroutineDispatcherProvider()).create(
            userWalletId = USER_WALLET_ID,
            uiState = uiState,
            scope = backgroundScope,
        )

    class InvalidationModel(
        private val case: String,
        val invalidate: TestScope.(PlacePredictionButtonStyle) -> Unit,
    ) {
        override fun toString(): String = case
    }
}