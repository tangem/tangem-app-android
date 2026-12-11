package com.tangem.feature.rating.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.feature.rating.toggles.RatingFeatureToggles
import com.tangem.feature.rating.ui.RatingFeedbackBS
import com.tangem.feature.rating.ui.RatingUM
import com.tangem.feature.swap.domain.SwapFeedbackUseCase
import com.tangem.feature.swap.domain.models.domain.SwapRating
import com.tangem.features.rating.RatingComponent
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import kotlin.coroutines.CoroutineContext

internal class RatingModelTest {

    private val swapFeedbackUseCase: SwapFeedbackUseCase = mockk()

    /** Emulates the repository cache for [TX_EXTERNAL_ID]; null = not loaded / no entry */
    private val cacheFlow = MutableStateFlow<SwapRating?>(null)

    private val appCoroutineScope = object : AppCoroutineScope {
        override val coroutineContext: CoroutineContext = Dispatchers.Unconfined
    }

    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)

    private val ratingFeatureToggles: RatingFeatureToggles = mockk()

    @BeforeEach
    fun reset() {
        clearMocks(swapFeedbackUseCase, uiMessageSender, ratingFeatureToggles)
        every { ratingFeatureToggles.isRateExperienceButtonEnabled } returns false
        cacheFlow.value = null
    }

    private fun buildModel(
        onEnsureLoaded: suspend () -> Unit = { cacheFlow.value = SwapRating.NotRated },
        onSubmit: suspend (SwapFeedbackUseCase.SubmitParams) -> Either<Throwable, Unit> = { Unit.right() },
    ): RatingModel {
        every { swapFeedbackUseCase.observeRating(TX_EXTERNAL_ID) } returns cacheFlow
        coEvery { swapFeedbackUseCase.ensureLoaded(TX_EXTERNAL_ID) } coAnswers { onEnsureLoaded() }
        coEvery { swapFeedbackUseCase.submit(any()) } coAnswers { onSubmit(firstArg()) }
        return RatingModel(
            dispatchers = TestingCoroutineDispatcherProvider(),
            paramsContainer = MutableParamsContainer(params()),
            swapFeedbackUseCase = swapFeedbackUseCase,
            uiMessageSender = uiMessageSender,
            appCoroutineScope = appCoroutineScope,
            ratingFeatureToggles = ratingFeatureToggles,
        )
    }

    private fun params() = RatingComponent.Params(
        txExternalId = TX_EXTERNAL_ID,
        providerName = PROVIDER_NAME,
        txExternalUrl = TX_EXTERNAL_URL,
        userWalletId = UserWalletId(USER_WALLET_ID_HEX),
    )

    private val RatingModel.ratingState get() = state.value.state
    private val RatingModel.feedbackContent get() = state.value.feedbackBottomSheet.content as? RatingFeedbackBS

    @Test
    fun `GIVEN load in flight WHEN model created THEN state is Loading until load completes`() = runTest {
        // Arrange
        val deferred = CompletableDeferred<Unit>()

        // Act
        val model = buildModel(onEnsureLoaded = { deferred.await() })

        // Assert
        assertThat(model.ratingState).isInstanceOf(RatingUM.RatingState.Loading::class.java)
        deferred.complete(Unit)
        assertThat(model.ratingState).isInstanceOf(RatingUM.RatingState.Unrated::class.java)
    }

    @Test
    fun `GIVEN no rating stored WHEN model created THEN state is Unrated with no selection`() = runTest {
        // Act
        val model = buildModel()

        // Assert
        val unrated = model.ratingState as RatingUM.RatingState.Unrated
        assertThat(unrated.selectedRating).isNull()
        assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
    }

    @Test
    fun `GIVEN load failed and nothing cached WHEN load finishes THEN state is Unrated`() = runTest {
        // Act — ensureLoaded completes without writing to the cache (load error is not cached)
        val model = buildModel(onEnsureLoaded = {})

        // Assert
        assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.Unrated(selectedRating = null))
    }

    @Test
    fun `GIVEN rating stored WHEN model created THEN state is AlreadyRated`() = runTest {
        // Act
        val model = buildModel(onEnsureLoaded = { cacheFlow.value = SwapRating.Rated(rating = 4) })

        // Assert
        assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.AlreadyRated(rating = 4))
    }

    @Test
    fun `GIVEN Unrated WHEN onRatingSelected THEN selection updated and feedback bottom sheet shown`() = runTest {
        // Arrange
        val model = buildModel()

        // Act
        model.onRatingSelected(3)

        // Assert
        val unrated = model.ratingState as RatingUM.RatingState.Unrated
        assertThat(unrated.selectedRating).isEqualTo(3)
        assertThat(model.state.value.feedbackBottomSheet.isShown).isTrue()
    }

    @Test
    fun `GIVEN AlreadyRated WHEN onRatingSelected THEN state unchanged`() = runTest {
        // Arrange
        val model = buildModel(onEnsureLoaded = { cacheFlow.value = SwapRating.Rated(rating = 4) })

        // Act
        model.onRatingSelected(3)

        // Assert
        assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.AlreadyRated(rating = 4))
        assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
    }

    @Test
    fun `GIVEN feedback bottom sheet shown WHEN onFeedbackChanged THEN feedbackText updated`() = runTest {
        // Arrange
        val model = buildModel()
        model.onRatingSelected(4)

        // Act
        model.feedbackContent!!.onFeedbackChanged("Great service!")

        // Assert
        assertThat(model.feedbackContent!!.feedbackText).isEqualTo("Great service!")
    }

    @Test
    fun `GIVEN rating selected WHEN onSubmit THEN use case called with deal data`() = runTest {
        // Arrange
        val model = buildModel()
        model.onRatingSelected(5)
        model.feedbackContent!!.onFeedbackChanged("Excellent!")

        // Act
        model.feedbackContent!!.onSubmit()

        // Assert
        coVerify(exactly = 1) {
            swapFeedbackUseCase.submit(
                SwapFeedbackUseCase.SubmitParams(
                    txExternalId = TX_EXTERNAL_ID,
                    providerName = PROVIDER_NAME,
                    txExternalUrl = TX_EXTERNAL_URL,
                    userWalletId = UserWalletId(USER_WALLET_ID_HEX),
                    rating = 5,
                    feedback = "Excellent!",
                ),
            )
        }
    }

    @Test
    fun `GIVEN rating selected WHEN onSubmit THEN state is AlreadyRated and bottom sheet hidden`() = runTest {
        // Arrange
        val model = buildModel()
        model.onRatingSelected(4)

        // Act
        model.feedbackContent!!.onSubmit()

        // Assert
        assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.AlreadyRated(rating = 4))
        assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
    }

    @Test
    fun `GIVEN AlreadyRated WHEN the stored entry disappears THEN state returns to Unrated`() = runTest {
        // Arrange
        val model = buildModel()
        model.onRatingSelected(4)
        model.feedbackContent!!.onSubmit()

        // Act — the entry was evicted from the store once it hit its cap
        cacheFlow.value = null

        // Assert
        assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.Unrated(selectedRating = null))
    }

    @Test
    fun `GIVEN POST in flight WHEN model destroyed THEN POST completes anyway`() = runTest {
        // Arrange
        val deferred = CompletableDeferred<Unit>()
        var delivered = false
        val model = buildModel(
            onSubmit = {
                deferred.await()
                delivered = true
                Unit.right()
            },
        )
        model.onRatingSelected(5)

        // Act — the sheet is closed while the POST is still running
        model.feedbackContent!!.onSubmit()
        model.onDestroy()
        deferred.complete(Unit)

        // Assert
        assertThat(delivered).isTrue()
    }

    @Test
    fun `GIVEN submit fails WHEN onSubmit THEN sheet stays open with the typed text and an error is shown`() =
        runTest {
            // Arrange
            val model = buildModel(onSubmit = { RuntimeException("HTTP 429").left() })
            model.onRatingSelected(4)
            model.feedbackContent!!.onFeedbackChanged("Too slow")

            // Act
            model.feedbackContent!!.onSubmit()

            // Assert
            assertThat(model.state.value.feedbackBottomSheet.isShown).isTrue()
            assertThat(model.feedbackContent!!.feedbackText).isEqualTo("Too slow")
            assertThat(model.feedbackContent!!.isSubmitting).isFalse()
            assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.Unrated(selectedRating = 4))
            verify(exactly = 1) { uiMessageSender.send(any<SnackbarMessage>()) }
        }

    @Test
    fun `GIVEN POST in flight WHEN onSubmit called again THEN button shows progress and use case called once`() =
        runTest {
            // Arrange
            val deferred = CompletableDeferred<Unit>()
            val model = buildModel(
                onSubmit = {
                    deferred.await()
                    Unit.right()
                },
            )
            model.onRatingSelected(5)
            model.feedbackContent!!.onSubmit()

            // Act
            val isSubmittingInFlight = model.feedbackContent!!.isSubmitting
            model.feedbackContent!!.onSubmit()
            deferred.complete(Unit)

            // Assert
            assertThat(isSubmittingInFlight).isTrue()
            coVerify(exactly = 1) { swapFeedbackUseCase.submit(any()) }
        }

    @Test
    fun `GIVEN submit succeeds but nothing is stored WHEN onSubmit THEN state is AlreadyRated anyway`() = runTest {
        // Arrange — the repository accepted the rating but its persistence produced no emission
        val model = buildModel(onSubmit = { Unit.right() })
        model.onRatingSelected(4)

        // Act
        model.feedbackContent!!.onSubmit()

        // Assert
        assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.AlreadyRated(rating = 4))
        assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
    }

    @Test
    fun `GIVEN inline stars WHEN submit succeeds THEN no feedback sent toast is shown`() = runTest {
        // Arrange
        val model = buildModel()
        model.onRatingSelected(4)

        // Act
        model.feedbackContent!!.onSubmit()

        // Assert
        verify(exactly = 0) { uiMessageSender.send(any<TangemToastMessage>()) }
    }

    @Test
    fun `GIVEN no rating selected WHEN onSubmit THEN use case not called`() = runTest {
        // Arrange
        buildModel()

        // Assert
        coVerify(exactly = 0) { swapFeedbackUseCase.submit(any()) }
    }

    @Nested
    inner class FlagOff {

        @Test
        fun `GIVEN flag off WHEN model created THEN rating is loaded from the service exactly once`() = runTest {
            // Act
            buildModel()

            // Assert
            coVerify(exactly = 1) { swapFeedbackUseCase.ensureLoaded(TX_EXTERNAL_ID) }
        }

        @Test
        fun `GIVEN flag off and Unrated WHEN rate experience clicked THEN sheet stays closed`() = runTest {
            // Arrange
            val model = buildModel()

            // Act
            model.state.value.onRateExperienceClick()

            // Assert
            assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
            assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.Unrated(selectedRating = null))
        }
    }

    @Nested
    inner class RateExperienceButton {

        @BeforeEach
        fun enableButton() {
            every { ratingFeatureToggles.isRateExperienceButtonEnabled } returns true
        }

        @Test
        fun `GIVEN nothing stored WHEN model created THEN rating service is not called and state is Unrated`() =
            runTest {
                // Act
                val model = buildModel()

                // Assert
                coVerify(exactly = 0) { swapFeedbackUseCase.ensureLoaded(any()) }
                coVerify(exactly = 0) { swapFeedbackUseCase.submit(any()) }
                assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.Unrated(selectedRating = null))
                assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
            }

        @Test
        fun `GIVEN rating stored locally WHEN model created THEN state is AlreadyRated without a remote read`() =
            runTest {
                // Arrange
                cacheFlow.value = SwapRating.Rated(rating = 2)

                // Act
                val model = buildModel()

                // Assert
                coVerify(exactly = 0) { swapFeedbackUseCase.ensureLoaded(any()) }
                assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.AlreadyRated(rating = 2))
            }

        @Test
        fun `GIVEN Unrated WHEN rate experience clicked THEN sheet opens with no stars selected`() = runTest {
            // Arrange
            val model = buildModel()

            // Act
            model.state.value.onRateExperienceClick()

            // Assert
            assertThat(model.state.value.feedbackBottomSheet.isShown).isTrue()
            assertThat(model.feedbackContent!!.selectedRating).isNull()
            assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.Unrated(selectedRating = null))
        }

        @Test
        fun `GIVEN AlreadyRated WHEN rate experience clicked THEN sheet stays closed`() = runTest {
            // Arrange
            cacheFlow.value = SwapRating.Rated(rating = 5)
            val model = buildModel()

            // Act
            model.state.value.onRateExperienceClick()

            // Assert
            assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
        }

        @Test
        fun `GIVEN sheet with typed feedback WHEN star selected THEN selection updated and text kept`() = runTest {
            // Arrange
            val model = buildModel()
            model.state.value.onRateExperienceClick()
            model.feedbackContent!!.onFeedbackChanged("Slow")

            // Act
            model.feedbackContent!!.onRatingSelected(3)

            // Assert
            assertThat(model.feedbackContent!!.selectedRating).isEqualTo(3)
            assertThat(model.feedbackContent!!.feedbackText).isEqualTo("Slow")
            assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.Unrated(selectedRating = 3))
        }

        @Test
        fun `GIVEN submit pending and sheet closed WHEN rate experience clicked THEN sheet stays closed and one request`() =
            runTest {
                // Arrange
                val deferred = CompletableDeferred<Unit>()
                val model = buildModel(
                    onSubmit = {
                        deferred.await()
                        Unit.right()
                    },
                )
                model.state.value.onRateExperienceClick()
                model.feedbackContent!!.onRatingSelected(4)
                model.feedbackContent!!.onSubmit()
                model.feedbackContent!!.onDismiss()

                // Act
                model.state.value.onRateExperienceClick()
                deferred.complete(Unit)

                // Assert
                assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
                coVerify(exactly = 1) { swapFeedbackUseCase.submit(any()) }
            }

        @Test
        fun `GIVEN no star selected WHEN send feedback THEN rating service is not called`() = runTest {
            // Arrange
            val model = buildModel()
            model.state.value.onRateExperienceClick()

            // Act
            model.feedbackContent!!.onSubmit()

            // Assert
            coVerify(exactly = 0) { swapFeedbackUseCase.submit(any()) }
        }

        @Test
        fun `GIVEN stars and feedback WHEN send feedback THEN exactly one request is sent with them`() = runTest {
            // Arrange
            val model = buildModel()
            model.state.value.onRateExperienceClick()
            model.feedbackContent!!.onRatingSelected(4)
            model.feedbackContent!!.onFeedbackChanged("Fast")

            // Act
            model.feedbackContent!!.onSubmit()

            // Assert
            coVerify(exactly = 1) {
                swapFeedbackUseCase.submit(
                    SwapFeedbackUseCase.SubmitParams(
                        txExternalId = TX_EXTERNAL_ID,
                        providerName = PROVIDER_NAME,
                        txExternalUrl = TX_EXTERNAL_URL,
                        userWalletId = UserWalletId(USER_WALLET_ID_HEX),
                        rating = 4,
                        feedback = "Fast",
                    ),
                )
            }
            coVerify(exactly = 0) { swapFeedbackUseCase.ensureLoaded(any()) }
        }

        @Test
        fun `GIVEN submit succeeds WHEN send feedback THEN sheet closes and button disabled and toast shown`() =
            runTest {
                // Arrange
                val model = buildModel()
                model.state.value.onRateExperienceClick()
                model.feedbackContent!!.onRatingSelected(5)

                // Act
                model.feedbackContent!!.onSubmit()

                // Assert
                assertThat(model.state.value.feedbackBottomSheet.isShown).isFalse()
                assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.AlreadyRated(rating = 5))
                verify(exactly = 1) {
                    uiMessageSender.send(
                        TangemToastMessage(
                            label = resourceReference(R.string.swapping_rate_feedback_sent),
                            appearance = TangemToast.Appearance.Success,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN submit fails WHEN send feedback THEN sheet stays open with an error and no toast`() = runTest {
            // Arrange
            val model = buildModel(onSubmit = { RuntimeException("HTTP 429").left() })
            model.state.value.onRateExperienceClick()
            model.feedbackContent!!.onRatingSelected(2)

            // Act
            model.feedbackContent!!.onSubmit()

            // Assert
            assertThat(model.state.value.feedbackBottomSheet.isShown).isTrue()
            assertThat(model.ratingState).isEqualTo(RatingUM.RatingState.Unrated(selectedRating = 2))
            verify(exactly = 1) { uiMessageSender.send(any<SnackbarMessage>()) }
            verify(exactly = 0) { uiMessageSender.send(any<TangemToastMessage>()) }
        }
    }

    private companion object {
        const val TX_EXTERNAL_ID = "tx-external-id"
        const val PROVIDER_NAME = "ChangeNow"
        const val TX_EXTERNAL_URL = "https://provider.example/tx"
        const val USER_WALLET_ID_HEX = "0011223344556677"
    }
}