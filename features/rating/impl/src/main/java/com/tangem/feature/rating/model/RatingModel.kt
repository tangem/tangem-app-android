package com.tangem.feature.rating.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.feature.rating.toggles.RatingFeatureToggles
import com.tangem.feature.rating.ui.RateExperienceTempTexts
import com.tangem.feature.rating.ui.RatingFeedbackBS
import com.tangem.feature.rating.ui.RatingUM
import com.tangem.feature.swap.domain.SwapFeedbackUseCase
import com.tangem.feature.swap.domain.models.domain.SwapRating
import com.tangem.features.rating.RatingComponent
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class RatingModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val swapFeedbackUseCase: SwapFeedbackUseCase,
    private val uiMessageSender: UiMessageSender,
    private val appCoroutineScope: AppCoroutineScope,
    ratingFeatureToggles: RatingFeatureToggles,
) : Model() {

    private val params: RatingComponent.Params = paramsContainer.require()

    /**
     * Read once, so a screen never switches between the inline stars and the button while it is open.
     * In this mode the rating is known only from the local store: the survey vendor is called solely on submit.
     */
    val isRateExperienceButtonEnabled: Boolean = ratingFeatureToggles.isRateExperienceButtonEnabled

    val state: StateFlow<RatingUM>
        field = MutableStateFlow(
            RatingUM(
                state = RatingUM.RatingState.Loading,
                feedbackBottomSheet = TangemBottomSheetConfig.Empty,
                onRatingSelected = ::onRatingSelected,
                onRateExperienceClick = ::onRateExperienceClick,
            ),
        )

    init {
        if (isRateExperienceButtonEnabled) {
            subscribeOnRatingUpdates()
        } else {
            modelScope.launch {
                swapFeedbackUseCase.ensureLoaded(params.txExternalId)
                subscribeOnRatingUpdates()
            }
        }
    }

    fun onRatingSelected(rating: Int) {
        state.update { current ->
            val ratingState = current.state as? RatingUM.RatingState.Unrated ?: return@update current
            val openContent = current.feedbackBottomSheet.content as? RatingFeedbackBS
            val feedbackBottomSheet = if (isRateExperienceButtonEnabled && openContent != null) {
                // The stars live inside the open sheet, so changing them must keep the text typed so far
                current.feedbackBottomSheet.copy(content = openContent.copy(selectedRating = rating))
            } else {
                buildFeedbackBottomSheet(rating)
            }
            current.copy(
                state = ratingState.copy(selectedRating = rating),
                feedbackBottomSheet = feedbackBottomSheet,
            )
        }
    }

    fun onRateExperienceClick() {
        state.update { current ->
            if (!isRateExperienceButtonEnabled || current.state !is RatingUM.RatingState.Unrated) {
                return@update current
            }
            if ((current.feedbackBottomSheet.content as? RatingFeedbackBS)?.isSubmitting == true) {
                return@update current
            }
            current.copy(
                state = RatingUM.RatingState.Unrated(selectedRating = null),
                feedbackBottomSheet = buildFeedbackBottomSheet(rating = null),
            )
        }
    }

    private fun subscribeOnRatingUpdates() {
        swapFeedbackUseCase.observeRating(params.txExternalId)
            .map(::toRatingState)
            .onEach(::applyRatingState)
            .launchIn(modelScope)
    }

    // A null means nothing is stored: either the remote load finished without storing anything (inline stars)
    // or the swap was never rated from this device (button). Either way the user is offered the rating.
    private fun toRatingState(entry: SwapRating?): RatingUM.RatingState {
        return when (entry) {
            is SwapRating.Rated -> RatingUM.RatingState.AlreadyRated(entry.rating)
            is SwapRating.NotRated -> RatingUM.RatingState.Unrated(selectedRating = null)
            null -> RatingUM.RatingState.Unrated(selectedRating = null)
        }
    }

    private fun applyRatingState(newState: RatingUM.RatingState) {
        state.update { current ->
            if (newState is RatingUM.RatingState.Unrated && current.state is RatingUM.RatingState.Unrated) {
                current // keep the user's selection
            } else if (newState is RatingUM.RatingState.AlreadyRated) {
                current.copy(
                    state = newState,
                    feedbackBottomSheet = current.feedbackBottomSheet.copy(isShown = false),
                )
            } else {
                current.copy(state = newState)
            }
        }
    }

    private fun onFeedbackChanged(text: String) {
        state.update { current ->
            val bs = current.feedbackBottomSheet
            val content = bs.content as? RatingFeedbackBS ?: return@update current
            current.copy(feedbackBottomSheet = bs.copy(content = content.copy(feedbackText = text)))
        }
    }

    private fun onDismissFeedbackBottomSheet() {
        state.update { current ->
            current.copy(feedbackBottomSheet = current.feedbackBottomSheet.copy(isShown = false))
        }
    }

    private fun onSubmit() {
        val current = state.value
        val ratingState = current.state as? RatingUM.RatingState.Unrated ?: return
        val selectedRating = ratingState.selectedRating ?: return
        val content = current.feedbackBottomSheet.content as? RatingFeedbackBS ?: return
        if (content.isSubmitting) return

        val submitParams = SwapFeedbackUseCase.SubmitParams(
            txExternalId = params.txExternalId,
            providerName = params.providerName,
            txExternalUrl = params.txExternalUrl,
            userWalletId = params.userWalletId,
            rating = selectedRating,
            feedback = content.feedbackText,
        )

        setSubmitting(isSubmitting = true)
        // The app scope outlives this model, so the POST is not lost when the details sheet is closed right
        // after sending. The success state is applied here rather than awaited from the rating observation:
        // persisting the rating can fail on its own, and the user must not be left on a spinner for it.
        appCoroutineScope.launch {
            swapFeedbackUseCase.submit(submitParams)
                .onRight {
                    applyRatingState(RatingUM.RatingState.AlreadyRated(rating = selectedRating))
                    if (isRateExperienceButtonEnabled) showFeedbackSentToast()
                }
                .onLeft { error ->
                    TangemLogger.e("RatingModel: failed to submit swap feedback: $error")
                    setSubmitting(isSubmitting = false)
                    uiMessageSender.send(SnackbarMessage(resourceReference(R.string.common_unknown_error)))
                }
        }
    }

    private fun showFeedbackSentToast() {
        uiMessageSender.send(
            TangemToastMessage(
                label = stringReference(RateExperienceTempTexts.FEEDBACK_SENT),
                appearance = TangemToast.Appearance.Success,
            ),
        )
    }

    private fun setSubmitting(isSubmitting: Boolean) {
        state.update { current ->
            val bs = current.feedbackBottomSheet
            val content = bs.content as? RatingFeedbackBS ?: return@update current
            current.copy(feedbackBottomSheet = bs.copy(content = content.copy(isSubmitting = isSubmitting)))
        }
    }

    private fun buildFeedbackBottomSheet(rating: Int?): TangemBottomSheetConfig {
        return TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = ::onDismissFeedbackBottomSheet,
            content = RatingFeedbackBS(
                selectedRating = rating,
                feedbackText = "",
                isSubmitting = false,
                onFeedbackChanged = ::onFeedbackChanged,
                onDismiss = ::onDismissFeedbackBottomSheet,
                onSubmit = ::onSubmit,
                onRatingSelected = ::onRatingSelected,
            ),
        )
    }
}