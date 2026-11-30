package com.tangem.features.tangempay.card.closure

import arrow.core.Either
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.CloseCardResult.Result
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.usecase.CloseTangemPayCardUseCase
import com.tangem.features.tangempay.details.impl.R
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import com.tangem.core.ui.R as CoreUiR

@Singleton
internal class TangemPayCardCloseCoordinator @Inject constructor(
    private val closeTangemPayCardUseCase: CloseTangemPayCardUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val analytics: AnalyticsEventHandler,
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    private val appCoroutineScope: AppCoroutineScope,
    private val paySupportRouting: PaySupportRouting,
) {

    val closedCards: SharedFlow<TangemPayClosedCard>
        field = MutableSharedFlow(extraBufferCapacity = CLOSED_CARDS_BUFFER)

    val noMailAppCards: SharedFlow<TangemPayNoMailAppCard>
        field = MutableSharedFlow(extraBufferCapacity = NO_MAIL_APP_CARDS_BUFFER)

    private val closingOrClosedCardIds = MutableStateFlow<Set<String>>(emptySet())

    fun isClosingOrClosed(cardId: String): Boolean = cardId in closingOrClosedCardIds.value

    suspend fun close(card: TangemPayClosingCard): Either<TangemPayApiError, Unit> {
        closingOrClosedCardIds.update { it + card.card.id }
        return closeTangemPayCardUseCase(
            userWalletId = card.userWalletId,
            card = card.card,
            onOrderEnded = { isCompleted -> onOrderEnded(card = card, isCompleted = isCompleted) },
        ).onLeft { error ->
            closingOrClosedCardIds.update { it - card.card.id }
            val result = if (error == TangemPayApiError.CardCloseLastCard) Result.LastCard else Result.Error
            analytics.send(TangemPayAnalyticsEvents.CloseCardResult(result))
        }
    }

    fun onCloseErrorDismissed() {
        analytics.send(TangemPayAnalyticsEvents.CloseCardErrorDismissed())
    }

    fun contactSupport(card: TangemPayClosingCard) {
        val paySupportContext = paySupportRouting.context(
            source = PaySupportSource.CLOSE_CARD_ERROR,
            customerId = card.customerId,
            card = card.card,
        )
        analytics.send(
            paySupportContext?.toRequestSupportEvent()
                ?: Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay),
        )
        val customerId = card.customerId ?: return
        appCoroutineScope.launch {
            sendFeedbackEmailUseCase(
                type = FeedbackEmailType.TangemPay.FeatureIsBeta(
                    walletMetaInfo = WalletMetaInfo(userWalletId = card.userWalletId),
                    customerId = customerId,
                ),
                paySupportContext = paySupportContext,
            ).onLeft { error -> emitNoMailAppCard(card = card, error = error) }
        }
    }

    private fun emitNoMailAppCard(card: TangemPayClosingCard, error: NoMailAppError) {
        noMailAppCards.tryEmit(
            TangemPayNoMailAppCard(userWalletId = card.userWalletId, cardId = card.card.id, error = error),
        )
    }

    private fun onOrderEnded(card: TangemPayClosingCard, isCompleted: Boolean) {
        if (isCompleted) {
            analytics.send(TangemPayAnalyticsEvents.CloseCardResult(Result.Success))
            closedCards.tryEmit(TangemPayClosedCard(userWalletId = card.userWalletId, cardId = card.card.id))
            uiMessageSender.send(
                SnackbarMessage(message = card.closedMessage(), startIconId = CoreUiR.drawable.ic_success_20),
            )
        } else {
            closingOrClosedCardIds.update { it - card.card.id }
            analytics.send(TangemPayAnalyticsEvents.CloseCardResult(Result.Error))
            uiMessageSender.send(
                ModalMessage(
                    closeCardErrorModalUM(
                        onContactSupportClick = { contactSupport(card) },
                        onOkClick = ::onCloseErrorDismissed,
                    ),
                ),
            )
        }
    }

    private fun TangemPayClosingCard.closedMessage(): TextReference = if (name != null) {
        resourceReference(R.string.tangempay_card_closed_toast_named, wrappedList(name))
    } else {
        resourceReference(R.string.tangempay_card_closed_toast, wrappedList(card.lastDigits))
    }

    private companion object {
        const val CLOSED_CARDS_BUFFER = 4
        const val NO_MAIL_APP_CARDS_BUFFER = 1
    }
}

internal data class TangemPayClosingCard(
    val userWalletId: UserWalletId,
    val card: TangemPayCard,
    val customerId: String?,
    val name: String?,
)

internal data class TangemPayClosedCard(
    val userWalletId: UserWalletId,
    val cardId: String,
)

internal data class TangemPayNoMailAppCard(
    val userWalletId: UserWalletId,
    val cardId: String,
    val error: NoMailAppError,
)