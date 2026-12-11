package com.tangem.features.jointaccount.join.model

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.status.utils.MainExpandedAccountsHolder
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.jointaccount.model.JointAccountFlowError
import com.tangem.domain.jointaccount.model.JointAccountJoinError
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.usecase.JoinJointAccountUseCase
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.SelectWalletUseCase
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.LimitSource
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.R as CoreUiR

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class JointAccountJoinModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val joinJointAccountUseCase: JoinJointAccountUseCase,
    private val singleAccountListSupplier: SingleAccountListSupplier,
    private val selectWalletUseCase: SelectWalletUseCase,
    private val expandedAccountsHolder: MainExpandedAccountsHolder,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
    private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    val draftHolder = JointAccountJoinDraftHolder()

    suspend fun join(inviteId: String, memberName: String): JoinResultAction {
        draftHolder.setDisplayName(displayName = memberName)

        val draft = draftHolder.draft.value
        val walletId = draft.selectedWalletId
        val config = draft.config
        val creatorAddress = draft.creatorAddress

        if (walletId == null || config == null || creatorAddress == null) {
            TangemLogger.e("Joint account join failed: the draft has no wallet or config from the preview step")
            showGenericError(JointAccountError(source = ErrorSource.Join, errorMessage = "Incomplete draft"))
            return JoinResultAction.None
        }

        if (isJointLimitReached(walletId = walletId)) {
            analyticsEventHandler.send(JointAccountAnalyticsEvent.NoticeAccountsLimitReached(LimitSource.Join))
            showJointLimitReached()
            return JoinResultAction.None
        }

        if (!ensureWalletLinked(userWalletId = walletId)) return JoinResultAction.None

        return joinJointAccountUseCase(
            userWalletId = walletId,
            inviteId = inviteId,
            config = config,
            creatorAddress = creatorAddress,
            memberName = memberName,
        ).fold(
            ifLeft = ::onJoinError,
            ifRight = { account -> onJoined(walletId = walletId, account = account) },
        )
    }

    private suspend fun onJoined(walletId: UserWalletId, account: JointAccount): JoinResultAction {
        analyticsEventHandler.send(
            JointAccountAnalyticsEvent.AccountJoined(
                membersCount = account.membersCount,
                threshold = account.threshold,
            ),
        )
        selectWalletUseCase(walletId).onLeft { error ->
            TangemLogger.e("Failed to select the wallet of the joined joint account: $error")
        }
        AccountId.forJointAccount(userWalletId = walletId, value = account.cryptoAccountId)
            .onRight(expandedAccountsHolder::expandAccount)
            .onLeft { error -> TangemLogger.e("Failed to expand the joined joint account: $error") }
        showAccountAdded()
        return JoinResultAction.OpenMain(userWalletId = walletId)
    }

    private suspend fun isJointLimitReached(walletId: UserWalletId): Boolean {
        val accountList = singleAccountListSupplier.getSyncOrNull(userWalletId = walletId) ?: return false

        return !accountList.canAddMoreJointAccounts
    }

    private suspend fun ensureWalletLinked(userWalletId: UserWalletId): Boolean {
        val userWallet = getUserWalletUseCase(userWalletId).getOrNull() ?: return true

        return ensureWalletLinkedUseCase(userWallet)
    }

    private fun onJoinError(error: JointAccountJoinError): JoinResultAction = when (error) {
        JointAccountFlowError.UserCancelled -> JoinResultAction.None
        is JointAccountJoinError.InvalidInvite -> {
            showInvalidInvite(cause = error.cause)
            JoinResultAction.CloseFlow
        }
        is JointAccountFlowError.InvalidDerivationIndex -> {
            TangemLogger.e("Joint account join failed: $error")
            showGenericError(JointAccountError(source = ErrorSource.Join, errorMessage = error.toString()))
            JoinResultAction.None
        }
        is JointAccountFlowError.Failed -> {
            TangemLogger.e("Joint account join failed", error.cause)
            showGenericError(JointAccountError(source = ErrorSource.Join, cause = error.cause))
            JoinResultAction.None
        }
    }

    private fun showJointLimitReached() {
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

    private fun showAccountAdded() {
        uiMessageSender.send(
            SnackbarMessage(
                message = resourceReference(CoreResR.string.joint_account_join_success_message),
                startIconId = CoreUiR.drawable.ic_success_20,
                isIconTinted = false,
            ),
        )
    }

    private fun showInvalidInvite(cause: Throwable) {
        analyticsEventHandler.send(JointAccountError(source = ErrorSource.Join, cause = cause))
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(CoreResR.string.joint_account_join_invalid_link_title),
                message = resourceReference(CoreResR.string.joint_account_join_invalid_link_subtitle),
            ),
        )
    }

    private fun showGenericError(analyticsEvent: JointAccountError) {
        analyticsEventHandler.send(analyticsEvent)
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(CoreResR.string.common_error),
                message = resourceReference(CoreResR.string.common_something_went_wrong),
            ),
        )
    }
}