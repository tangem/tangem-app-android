package com.tangem.features.jointaccount.creation.model

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.jointaccount.model.JointAccountConfig
import com.tangem.domain.jointaccount.model.JointAccountCreationError
import com.tangem.domain.jointaccount.model.JointAccountFlowError
import com.tangem.domain.jointaccount.usecase.CreateJointAccountUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.LimitSource
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class JointAccountCreationModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val createJointAccount: CreateJointAccountUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
    private val router: Router,
    private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    private val logger = TangemLogger.withTag(tag = "JointAccountCreation")

    val draftHolder = JointAccountCreationDraftHolder()

    /**
     * Runs the creation: one card tap, then the account is registered and the flow lands on the members screen.
     *
     * Suspends until the whole operation completes — the display-name button stays in its loading state for
     * exactly that long.
     */
    suspend fun createAccount(displayName: String) {
        val draft = draftHolder.draft.value
        val config = draft.config
        val composition = draft.composition

        if (config == null || composition == null) {
            logger.e(messageString = "Creation draft is incomplete: config or composition is missing")
            showError(JointAccountError(source = ErrorSource.Create, errorMessage = "Incomplete draft"))
            return
        }

        if (!ensureWalletLinked(userWalletId = config.walletId)) return

        createJointAccount(
            userWalletId = config.walletId,
            config = JointAccountConfig(
                name = config.name.trim(),
                icon = config.icon.name,
                iconColor = config.color.name,
                membersCount = composition.totalMembers,
                threshold = composition.requiredToSign,
            ),
            creatorName = displayName,
        ).fold(
            ifLeft = ::onCreationError,
            ifRight = { account ->
                analyticsEventHandler.send(
                    JointAccountAnalyticsEvent.JointAccountCreated(
                        membersCount = account.membersCount,
                        threshold = account.threshold,
                    ),
                )
                openMembers(userWalletId = config.walletId, cryptoAccountId = account.cryptoAccountId)
            },
        )
    }

    private suspend fun ensureWalletLinked(userWalletId: UserWalletId): Boolean {
        val userWallet = getUserWalletUseCase(userWalletId).getOrNull() ?: return true

        return ensureWalletLinkedUseCase(userWallet)
    }

    // TODO: a separate task will split the cases apart — "the account exists but is not in the list" deserves
    //  a contact-support wording rather than the generic dialog.
    private fun onCreationError(error: JointAccountCreationError) {
        when (error) {
            // Dismissing the card session is not a failure: the form stays as it was
            JointAccountFlowError.UserCancelled -> Unit
            JointAccountCreationError.ExistingAccountNotFound,
            JointAccountCreationError.IndexTakenByAnotherAccount,
            is JointAccountFlowError.InvalidDerivationIndex,
            -> {
                logger.e(messageString = "Joint account creation failed: $error")
                showError(JointAccountError(source = ErrorSource.Create, errorMessage = error.toString()))
            }
            JointAccountCreationError.AccountsLimitReached -> showJointLimitReached()
            is JointAccountFlowError.Failed -> {
                logger.e(messageString = "Joint account creation failed", throwable = error.cause)
                showError(JointAccountError(source = ErrorSource.Create, cause = error.cause))
            }
        }
    }

    /** The wallet stays under the members screen, so closing it lands on the wallet instead of leaving the app */
    private fun openMembers(userWalletId: UserWalletId, cryptoAccountId: String) {
        router.replaceAll(
            WalletFeatureEntry,
            JointAccountFeatureEntry.JointAccountMembers(
                userWalletId = userWalletId,
                cryptoAccountId = cryptoAccountId,
            ),
        )
    }

    private fun showJointLimitReached() {
        analyticsEventHandler.send(JointAccountAnalyticsEvent.NoticeAccountsLimitReached(LimitSource.Create))
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(CoreResR.string.account_add_limit_dialog_title),
                message = resourceReference(
                    id = CoreResR.string.account_add_limit_dialog_description,
                    formatArgs = wrappedList(AccountList.MAX_JOINT_ACCOUNTS_COUNT.toString()),
                ),
                firstActionBuilder = { okAction() },
            ),
        )
    }

    private fun showError(analyticsEvent: JointAccountError) {
        analyticsEventHandler.send(analyticsEvent)
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(CoreResR.string.common_something_went_wrong),
                message = resourceReference(CoreResR.string.account_could_not_create),
            ),
        )
    }

    fun closeFlow(isShortFlow: Boolean) {
        when {
            !isShortFlow -> router.pop()
            draftHolder.draft.value.walletId != null -> router.replaceAll(WalletFeatureEntry)
            else -> router.replaceAll(IntroductionFeatureEntry())
        }
    }
}