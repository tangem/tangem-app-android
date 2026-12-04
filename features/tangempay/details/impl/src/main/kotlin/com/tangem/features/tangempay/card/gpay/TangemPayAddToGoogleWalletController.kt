package com.tangem.features.tangempay.card.gpay

import android.content.Context
import arrow.core.getOrElse
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.error.UniversalError
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.repository.TangemPayCardDetailsRepository
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.common.TangemPayMessagesFactory
import com.tangem.features.tangempay.details.impl.R
import com.tangem.spend.pushProvisioning.GoogleWalletProvisioner
import com.tangem.spend.pushProvisioning.GoogleWalletProvisioner.AddResult
import com.tangem.spend.pushProvisioning.GoogleWalletProvisioner.CardStatus
import com.tangem.spend.pushProvisioning.GoogleWalletProvisioner.Environment
import com.tangem.spend.pushProvisioning.GoogleWalletProvisioner.FailureReason
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

private const val LOG_TAG = "TangemPay: GoogleWallet"
private const val LAST_DIGITS_LENGTH = 4
private const val EXPERIMENT_KEY = "twi_1062_google_wallet_push_provisioning"
private const val ON_VARIANT = "on"
private const val OFF_VARIANT = "off"

@Suppress("LongParameterList")
internal class TangemPayAddToGoogleWalletController @AssistedInject constructor(
    @Assisted private val scope: CoroutineScope,
    @Assisted private val userWalletId: UserWalletId,
    @ApplicationContext private val context: Context,
    private val provisioner: GoogleWalletProvisioner,
    private val cardDetailsRepository: TangemPayCardDetailsRepository,
    private val uiMessageSender: UiMessageSender,
    private val analytics: AnalyticsEventHandler,
    private val abTestsManager: ABTestsManager,
    featureToggles: TangemPayFeatureToggles,
) {

    private val logger = TangemLogger.withTag(LOG_TAG)

    private var availability = if (featureToggles.isGoogleWalletPushProvisioningEnabled) {
        Availability.RESOLVING
    } else {
        Availability.DISABLED
    }

    @RemoveWithToggle(
        toggleName = "TWI_1062_GOOGLE_WALLET_PUSH_PROVISIONING_ENABLED",
        description = "debug switch, drop TWI_1062_GOOGLE_WALLET_BUTTON_ALWAYS_SHOWN and inline false",
    )
    private val isButtonAlwaysShown = featureToggles.isGoogleWalletButtonAlwaysShown

    val entry: StateFlow<Entry>
        field = MutableStateFlow<Entry>(Entry.Hidden)

    private var card: TangemPayCard? = null
    private var walletCards: List<TangemPayCard> = emptyList()
    private var frozenState = TangemPayCardFrozenState.Pending
    private val walletStatuses = mutableMapOf<String, CardStatus>()
    private val checkedCardIds = mutableSetOf<String>()
    private var checkingCardId: String? = null
    private var isStarted = false
    private var addingCardId: String? = null

    private val statusCheckJobHolder = JobHolder()
    private val walletChangesJobHolder = JobHolder()

    init {
        if (availability == Availability.RESOLVING) resolveAvailability()
    }

    fun updateCards(cards: List<TangemPayCard>) {
        walletCards = cards
        checkWalletStatuses()
    }

    fun selectCard(card: TangemPayCard?) {
        this.card = card
        if (card != null && card.needsStatusCheck() && card.id != checkingCardId) {
            restartStatusChecks()
        } else {
            checkWalletStatuses()
        }
        updateEntry()
    }

    fun updateFrozenState(frozenState: TangemPayCardFrozenState) {
        this.frozenState = frozenState
        updateEntry()
    }

    fun onStart() {
        isStarted = true
        if (availability != Availability.ENABLED) return
        if (!statusCheckJobHolder.isActive) {
            checkedCardIds.clear()
            checkWalletStatuses()
        }
        observeWalletChanges()
    }

    fun onStop() {
        isStarted = false
        walletChangesJobHolder.cancel()
    }

    fun onAddClick() {
        val card = card ?: return
        if (entry.value !is Entry.Button || addingCardId == card.id) return
        if (addingCardId != null || provisioner.isAdditionInProgress) {
            logger.i("Another card is being added to Google Wallet, tap ignored")
            return
        }

        val walletStatus = walletStatuses[card.id]
        logger.i("Add to Google Wallet tapped, card status: $walletStatus")
        analytics.send(TangemPayAnalyticsEvents.AddToWalletClicked())
        val isVerificationPending = walletStatus == CardStatus.Incomplete
        setAddingCard(cardId = card.id)
        scope.launch {
            try {
                val result = if (isVerificationPending) {
                    provisioner.resumeAddingCard(
                        lastFourDigits = card.lastDigits,
                        displayName = card.walletDisplayName(),
                    )
                } else {
                    pushCard(card)
                }
                if (result != null) onAddResult(card = card, result = result)
            } finally {
                setAddingCard(cardId = null)
            }
        }
    }

    private suspend fun pushCard(card: TangemPayCard): AddResult? {
        val payEnvironment = if (cardDetailsRepository.isProductionEnvironment()) Environment.PROD else Environment.TEST
        if (payEnvironment != provisioner.environment) {
            logger.e("Google Wallet SDK environment ${provisioner.environment} differs from Tangem Pay $payEnvironment")
            showError()
            return null
        }

        val provisioningData = cardDetailsRepository.getProvisioningData(userWalletId = userWalletId, cardId = card.id)
            .getOrElse { error ->
                logger.e("Failed to get the card provisioning data: $error")
                if (error.isRetryable()) showNetworkError() else showError()
                return null
            }

        if (!isStarted) {
            logger.i("Card screen stopped while the card data was loading, adding skipped")
            return null
        }

        return provisioner.addCard(
            GoogleWalletProvisioner.Card(
                processorCardId = provisioningData.processorCardId,
                cardSecret = provisioningData.cardSecret,
                lastFourDigits = card.lastDigits,
                displayName = card.walletDisplayName(),
                environment = payEnvironment,
            ),
        )
    }

    private fun onAddResult(card: TangemPayCard, result: AddResult) {
        when (result) {
            AddResult.Added, AddResult.AlreadyAdded -> markAsAdded(card)
            AddResult.Cancelled -> Unit
            is AddResult.Failed -> showFailure(result.reason)
        }
        checkedCardIds -= card.id
        restartStatusChecks()
    }

    private fun markAsAdded(addedCard: TangemPayCard) {
        walletStatuses[addedCard.id] = CardStatus.Added
        updateEntry()
    }

    private fun showFailure(reason: FailureReason) {
        when (reason) {
            FailureReason.ADDITION_IN_PROGRESS,
            FailureReason.TOKENIZATION_DECLINED,
            -> Unit
            FailureReason.NETWORK_ERROR -> showNetworkError()
            FailureReason.TOO_MANY_ATTEMPTS -> showRateLimitError()
            FailureReason.UNSUPPORTED -> showWalletUnavailableError()
            FailureReason.NO_ACTIVITY,
            FailureReason.ENVIRONMENT_MISMATCH,
            FailureReason.TOKEN_LOOKUP_FAILED,
            FailureReason.NO_TOKEN_AWAITING_VERIFICATION,
            FailureReason.GOOGLE_WALLET_ERROR,
            FailureReason.MEAWALLET_ERROR,
            FailureReason.UNEXPECTED_ERROR,
            -> showError()
        }
    }

    private fun showError() {
        uiMessageSender.send(TangemPayMessagesFactory.createAddToGoogleWalletError())
    }

    private fun showNetworkError() {
        uiMessageSender.send(TangemPayMessagesFactory.createAddToGoogleWalletNetworkError())
    }

    private fun showRateLimitError() {
        uiMessageSender.send(TangemPayMessagesFactory.createAddToGoogleWalletRateLimitError())
    }

    private fun showWalletUnavailableError() {
        uiMessageSender.send(TangemPayMessagesFactory.createAddToGoogleWalletUnavailableError())
    }

    private fun resolveAvailability() {
        scope.launch {
            val variant = abTestsManager.getValue(key = EXPERIMENT_KEY, defaultValue = OFF_VARIANT)
            logger.i("Push provisioning experiment variant: $variant")
            availability = if (variant == ON_VARIANT) Availability.ENABLED else Availability.DISABLED
            if (availability == Availability.ENABLED) {
                checkWalletStatuses()
                if (isStarted) observeWalletChanges()
            }
            updateEntry()
        }
    }

    private fun observeWalletChanges() {
        provisioner.walletChanges
            .onEach {
                checkedCardIds.clear()
                restartStatusChecks()
            }
            .launchIn(scope)
            .saveIn(walletChangesJobHolder)
    }

    private fun restartStatusChecks() {
        statusCheckJobHolder.cancel()
        checkingCardId = null
        checkWalletStatuses()
    }

    private fun checkWalletStatuses() {
        if (availability != Availability.ENABLED || statusCheckJobHolder.isActive) return
        if (nextCardToCheck() == null) return
        scope.launch {
            while (true) {
                val checkedCard = nextCardToCheck() ?: break
                checkingCardId = checkedCard.id
                val status = provisioner.getCardStatus(lastFourDigits = checkedCard.lastDigits)
                checkingCardId = null
                checkedCardIds += checkedCard.id
                saveWalletStatus(cardId = checkedCard.id, status = status)
                updateEntry()
            }
        }.saveIn(statusCheckJobHolder)
    }

    private fun nextCardToCheck(): TangemPayCard? = card?.takeIf { it.needsStatusCheck() }
        ?: walletCards.firstOrNull { it.id !in walletStatuses && it.needsStatusCheck() }

    private fun saveWalletStatus(cardId: String, status: CardStatus) {
        val isKnownStatusKept = status == CardStatus.Unknown && cardId in walletStatuses
        if (!isKnownStatusKept) walletStatuses[cardId] = status
    }

    private fun setAddingCard(cardId: String?) {
        addingCardId = cardId
        updateEntry()
    }

    private fun updateEntry() {
        entry.value = resolveEntry()
    }

    private fun resolveEntry(): Entry {
        val isUnfrozen = frozenState == TangemPayCardFrozenState.Unfrozen
        return when (availability) {
            Availability.RESOLVING -> Entry.Hidden
            Availability.DISABLED -> if (isUnfrozen) Entry.ManualGuide else Entry.Hidden
            Availability.ENABLED -> resolvePushProvisioningEntry(isUnfrozen)
        }
    }

    private fun resolvePushProvisioningEntry(isUnfrozen: Boolean): Entry {
        val card = card
        if (card?.canBeAddedToWallet() != true || !isUnfrozen) return Entry.Hidden

        val status = walletStatuses[card.id]
        return when {
            isButtonAlwaysShown || status == CardStatus.NotAdded || status == CardStatus.Incomplete -> {
                Entry.Button(isLoading = addingCardId == card.id)
            }
            status == CardStatus.Unsupported -> Entry.ManualGuide
            status == CardStatus.Added -> Entry.Added
            else -> Entry.Hidden
        }
    }

    private fun TangemPayCard.needsStatusCheck(): Boolean = id !in checkedCardIds && canBeAddedToWallet()

    private fun TangemPayCard.canBeAddedToWallet(): Boolean = state == TangemPayCardState.Active &&
        cardStatus.isActive &&
        !isPlaceholder &&
        lastDigits.length == LAST_DIGITS_LENGTH

    private fun TangemPayCard.walletDisplayName(): String =
        displayName?.value ?: context.getString(R.string.tangempay_title)

    private fun UniversalError.isRetryable(): Boolean =
        this == TangemPayApiError.UnknownWithoutCode || this == TangemPayApiError.ServerUnavailable

    sealed interface Entry {
        data object Hidden : Entry
        data object ManualGuide : Entry
        data class Button(val isLoading: Boolean) : Entry
        data object Added : Entry
    }

    private enum class Availability { RESOLVING, ENABLED, DISABLED }

    @AssistedFactory
    interface Factory {
        fun create(scope: CoroutineScope, userWalletId: UserWalletId): TangemPayAddToGoogleWalletController
    }
}