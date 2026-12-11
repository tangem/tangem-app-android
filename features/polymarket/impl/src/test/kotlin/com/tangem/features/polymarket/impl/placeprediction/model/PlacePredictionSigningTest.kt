package com.tangem.features.polymarket.impl.placeprediction.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PredictionOrderSessionKeyWindow
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetSubmitTransformer
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import com.tangem.utils.transformer.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Duration

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PlacePredictionSigningTest : PlacePredictionModelTestBase() {

    private val uiState = MutableStateFlow(PlacePredictionUM.initial(side = PredictionOrderSide.BUY))

    @BeforeEach
    fun enableSessionKeys() {
        uiState.value = PlacePredictionUM.initial(side = PredictionOrderSide.BUY)
        every { featureToggles.isPolymarketFastOrdersEnabled } returns true
        every { getUserWalletUseCase(any()) } returns coldWallet().right()
    }

    @Test
    fun `GIVEN a card wallet WHEN nothing is started yet THEN the card style is shown and the signer is unknown`() =
        runTest {
            // Act
            createSigning()
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
            assertThat(uiState.value.isSignerKnown).isFalse()
        }

    @Test
    fun `GIVEN an unknown wallet WHEN started THEN the hold style is known and nothing is observed`() = runTest {
        // Arrange
        every { getUserWalletUseCase(any()) } returns GetUserWalletError.UserWalletNotFound.left()
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()

        // Act
        signing.start()
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.HOLD)
        assertThat(uiState.value.isSignerKnown).isTrue()
        verify(exactly = 0) { observeSessionKeyWindowUseCase(userWalletId = any()) }
    }

    @Test
    fun `GIVEN an open signing window WHEN started THEN the plain style comes with the prepared signing`() = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()

        // Act
        signing.start()
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
        assertThat(uiState.value.isSignerKnown).isTrue()
        assertThat(signing.sessionKeySigning).isSameInstanceAs(PREPARED_SIGNING)
    }

    @Test
    fun `GIVEN a signing window without a prepared signing WHEN started THEN the plain style comes without a prepared signing`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = PredictionOrderSessionKeyWindow(prepared = null, closesAt = SIGNING_CLOSES_AT)
            val signing = createSigning()

            // Act
            signing.start()
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(signing.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN a window without a prepared signing WHEN the prepared one follows THEN the prepared signing is kept`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = PredictionOrderSessionKeyWindow(prepared = null, closesAt = SIGNING_CLOSES_AT)
            val signing = createSigning()
            signing.start()
            runCurrent()

            // Act
            sessionKeyWindow.value = SIGNING_WINDOW
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(signing.sessionKeySigning).isSameInstanceAs(PREPARED_SIGNING)
        }

    @Test
    fun `GIVEN a prepared signing WHEN another prepared signing follows THEN the new one is kept`() = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()
        val newPrepared = PREPARED_SIGNING.copy(validUntil = PREPARED_SIGNING.validUntil + Duration.ofMinutes(1))

        // Act
        sessionKeyWindow.value = PredictionOrderSessionKeyWindow(prepared = newPrepared, closesAt = SIGNING_CLOSES_AT)
        runCurrent()

        // Assert
        assertThat(signing.sessionKeySigning).isSameInstanceAs(newPrepared)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a prepared signing WHEN the session key is dropped THEN the card style comes without a prepared signing`(
        model: DropModel,
    ) = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()

        // Act
        model.drop(this, signing)
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        assertThat(uiState.value.isSignerKnown).isTrue()
        assertThat(signing.sessionKeySigning).isNull()
    }

    @Test
    fun `GIVEN a lost session key WHEN the signing window reopens THEN the new prepared signing is kept`() = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()
        signing.onSessionKeyLost()

        // Act
        sessionKeyWindow.value = null
        runCurrent()
        sessionKeyWindow.value = SIGNING_WINDOW
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
        assertThat(signing.sessionKeySigning).isSameInstanceAs(PREPARED_SIGNING)
    }

    @Test
    fun `GIVEN a prepared signing WHEN the checks stop THEN the plain style stays without a prepared signing`() = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()

        // Act
        signing.stop()
        sessionKeyWindow.value = null
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
        assertThat(uiState.value.isSignerKnown).isTrue()
        assertThat(signing.sessionKeySigning).isNull()
    }

    @Test
    fun `GIVEN stopped checks WHEN started again THEN the first emission replaces the last signer`() = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()
        signing.stop()
        sessionKeyWindow.value = null

        // Act
        signing.start()
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        assertThat(signing.sessionKeySigning).isNull()
    }

    @Test
    fun `GIVEN a prepared signing WHEN a window without a prepared signing follows THEN the prepared signing is cleared`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val signing = createSigning()
            signing.start()
            runCurrent()

            // Act
            sessionKeyWindow.value = PredictionOrderSessionKeyWindow(prepared = null, closesAt = SIGNING_CLOSES_AT)
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(signing.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN a hot wallet without a signing window WHEN started THEN the hold style is known`() = runTest {
        // Arrange
        every { getUserWalletUseCase(any()) } returns hotWallet().right()
        val signing = createSigning()

        // Act
        signing.start()
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.HOLD)
        assertThat(uiState.value.isSignerKnown).isTrue()
    }

    @Test
    fun `GIVEN a prepared signing WHEN fast orders are turned off and started again THEN the owner style comes without a prepared signing`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val signing = createSigning()
            signing.start()
            runCurrent()
            every { featureToggles.isPolymarketFastOrdersEnabled } returns false

            // Act
            signing.start()
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
            assertThat(signing.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN a prepared signing WHEN the placement fails and the new lookup finds no window THEN the card style comes`() = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()
        every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns MutableStateFlow(null)

        // Act
        signing.recheck()
        val signingAfterFailure = signing.sessionKeySigning
        runCurrent()

        // Assert
        assertThat(signingAfterFailure).isNull()
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        verify(exactly = 2) { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN a prepared signing WHEN the placement fails and the lookup has not answered THEN the plain button is disabled`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val signing = createSigning()
            signing.start()
            runCurrent()
            every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns flow { awaitCancellation() }

            // Act
            signing.recheck()
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(uiState.value.isSignerKnown).isFalse()
            assertThat(signing.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN checks stopped WHEN a placement fails late THEN nothing is re-observed`() = runTest {
        // Arrange
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()
        signing.stop()

        // Act
        signing.recheck()
        runCurrent()

        // Assert
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
        assertThat(uiState.value.isSignerKnown).isTrue()
        verify(exactly = 1) { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN a submit in progress WHEN the signing window closes THEN the button keeps its style until the submit ends`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val signing = createSigning()
            signing.start()
            runCurrent()
            uiState.update(SetSubmitTransformer(submit = SubmitUM.Signing))
            runCurrent()

            // Act
            sessionKeyWindow.value = null
            runCurrent()
            val styleWhileSubmitting = uiState.value.placeButtonStyle
            uiState.update(SetSubmitTransformer(submit = SubmitUM.Idle))
            runCurrent()

            // Assert
            assertThat(styleWhileSubmitting).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        }

    @Test
    fun `GIVEN a plain button WHEN the window closed while stopped THEN the start shows the card before the lookup answers`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val signing = createSigning()
            signing.start()
            runCurrent()
            signing.stop()
            serverNowMillis = { SIGNING_CLOSES_AT.toEpochMilli() }
            every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns flow { awaitCancellation() }

            // Act
            signing.start()
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
            assertThat(uiState.value.isSignerKnown).isTrue()
            assertThat(signing.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN a restarted lookup that hangs WHEN the last window closes THEN the card is shown`() = runTest {
        // Arrange
        serverNowMillis = { SIGNING_CLOSES_AT.toEpochMilli() - REMAINING_WINDOW_MILLIS + testScheduler.currentTime }
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()
        signing.stop()
        every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns flow { awaitCancellation() }
        signing.start()
        runCurrent()

        // Act
        advanceTimeBy(delayTimeMillis = REMAINING_WINDOW_MILLIS - 1)
        val beforeClose = uiState.value.placeButtonStyle
        advanceTimeBy(delayTimeMillis = 2)

        // Assert
        assertThat(beforeClose).isEqualTo(PlaceButtonStyleUM.PLAIN)
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
    }

    @Test
    fun `GIVEN a restarted lookup WHEN it answers before the last window closes THEN the new window stays open`() =
        runTest {
            // Arrange
            serverNowMillis = { SIGNING_CLOSES_AT.toEpochMilli() - REMAINING_WINDOW_MILLIS + testScheduler.currentTime }
            sessionKeyWindow.value = SIGNING_WINDOW
            val signing = createSigning()
            signing.start()
            runCurrent()
            signing.stop()
            sessionKeyWindow.value = SIGNING_WINDOW.copy(closesAt = SIGNING_CLOSES_AT + Duration.ofHours(1))
            signing.start()
            runCurrent()

            // Act
            advanceTimeBy(delayTimeMillis = REMAINING_WINDOW_MILLIS + 1)

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(signing.sessionKeySigning).isSameInstanceAs(PREPARED_SIGNING)
        }

    @Test
    fun `GIVEN a prepared signing WHEN started again without a stop THEN no prepared signing is held before the new lookup answers`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val signing = createSigning()
            signing.start()
            runCurrent()
            every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns flow { awaitCancellation() }

            // Act
            signing.start()
            runCurrent()

            // Assert
            assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(signing.sessionKeySigning).isNull()
        }

    @Test
    fun `GIVEN a submit in progress WHEN the placement fails THEN the button is disabled only once the submit ends`() =
        runTest {
            // Arrange
            sessionKeyWindow.value = SIGNING_WINDOW
            val signing = createSigning()
            signing.start()
            runCurrent()
            every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns flow { awaitCancellation() }
            uiState.update(SetSubmitTransformer(submit = SubmitUM.Signing))
            runCurrent()

            // Act
            signing.recheck()
            runCurrent()
            val knownWhileSubmitting = uiState.value.isSignerKnown
            uiState.update(SetSubmitTransformer(submit = SubmitUM.Idle))
            runCurrent()

            // Assert
            assertThat(knownWhileSubmitting).isTrue()
            assertThat(uiState.value.isSignerKnown).isFalse()
        }

    @Test
    fun `GIVEN a failed placement and a hanging lookup WHEN the last window closes THEN the card is shown`() = runTest {
        // Arrange
        serverNowMillis = { SIGNING_CLOSES_AT.toEpochMilli() - REMAINING_WINDOW_MILLIS + testScheduler.currentTime }
        sessionKeyWindow.value = SIGNING_WINDOW
        val signing = createSigning()
        signing.start()
        runCurrent()
        every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns flow { awaitCancellation() }
        signing.recheck()
        runCurrent()

        // Act
        advanceTimeBy(delayTimeMillis = REMAINING_WINDOW_MILLIS - 1)
        val knownBeforeClose = uiState.value.isSignerKnown
        advanceTimeBy(delayTimeMillis = 2)

        // Assert
        assertThat(knownBeforeClose).isFalse()
        assertThat(uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        assertThat(uiState.value.isSignerKnown).isTrue()
    }

    private fun provideTestModels() = listOf(
        DropModel(case = "the signing window closes") {
            sessionKeyWindow.value = null
        },
        DropModel(case = "the session key is lost") { signing -> signing.onSessionKeyLost() },
    )

    private fun TestScope.createSigning(): PlacePredictionSigning =
        createSigningFactory(dispatchers = createTestingCoroutineDispatcherProvider()).create(
            userWalletId = USER_WALLET_ID,
            uiState = uiState,
            scope = backgroundScope,
        )

    class DropModel(
        private val case: String,
        val drop: TestScope.(PlacePredictionSigning) -> Unit,
    ) {
        override fun toString(): String = case
    }

    private companion object {
        const val REMAINING_WINDOW_MILLIS = 60_000L
    }
}