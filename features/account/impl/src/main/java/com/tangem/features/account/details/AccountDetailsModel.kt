package com.tangem.features.account.details

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.tangem.common.ui.account.CryptoPortfolioIconConverter
import com.tangem.common.ui.account.toUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.ToastMessage
import com.tangem.domain.account.status.producer.SingleAccountStatusProducer
import com.tangem.domain.account.status.supplier.SingleAccountStatusSupplier
import com.tangem.domain.account.status.usecase.ArchiveCryptoPortfolioUseCase
import com.tangem.domain.account.supplier.SingleAccountSupplier
import com.tangem.domain.jointaccount.polling.JointAccountPollingCoordinator
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.JointAccountStatusValue
import com.tangem.domain.models.account.derivationIndex
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.account.AccountDetailsComponent
import com.tangem.features.account.analytics.AccountSettingsAnalyticEvents
import com.tangem.features.account.details.entity.AccountDetailsUM
import com.tangem.features.account.details.entity.AccountDetailsUM.ArchiveMode
import com.tangem.features.account.details.entity.AccountDetailsSheetConfig
import com.tangem.features.account.entry.AccountInnerRoute
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class AccountDetailsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    singleAccountSupplier: SingleAccountSupplier,
    getUserWalletUseCase: GetUserWalletUseCase,
    singleAccountStatusSupplier: SingleAccountStatusSupplier,
    private val messageSender: UiMessageSender,
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val archiveCryptoPortfolioUseCase: ArchiveCryptoPortfolioUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val jointAccountPollingCoordinator: JointAccountPollingCoordinator,
) : Model() {

    private val params = paramsContainer.require<AccountDetailsComponent.Params>()

    private val isMultiCurrency: Boolean = getUserWalletUseCase(params.account.accountId.userWalletId)
        .getOrNull()
        ?.isMultiCurrency == true

    private val accountId = params.account.accountId

    val bottomSheetNavigation: SlotNavigation<AccountDetailsSheetConfig> = SlotNavigation()

    private val isResumed = MutableStateFlow(false)

    val uiState: StateFlow<AccountDetailsUM>
        field = MutableStateFlow(
            when (val account = params.account) {
                is Account.Personal -> buildPersonalUI(account)
                is Account.Joint -> buildJointUI(account, status = null)
            },
        )

    init {
        analyticsEventHandler.send(AccountSettingsAnalyticEvents.AccountSettingsScreenOpened())

        when (params.account) {
            is Account.Personal -> singleAccountSupplier.filterPersonalAccount(accountId)
                .map { account -> buildPersonalUI(account) }
            is Account.Joint -> singleAccountStatusSupplier(SingleAccountStatusProducer.Params(accountId))
                .filterIsInstance<AccountStatus.Joint>()
                .map { status -> buildJointUI(status.account, status) }
        }
            .onEach { newState -> uiState.update { newState } }
            .launchIn(modelScope)

        subscribeJointAccountPolling()
    }

    fun onResume() {
        isResumed.value = true
    }

    fun onPause() {
        isResumed.value = false
    }

    /** The backend does not push joint account changes — a member joining, activation — so the screen polls */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun subscribeJointAccountPolling() {
        if (params.account !is Account.Joint) return

        isResumed
            .flatMapLatest { resumed ->
                if (resumed) jointAccountPollingCoordinator.poll(walletId = accountId.userWalletId) else emptyFlow()
            }
            .launchIn(modelScope)
    }

    private fun onEditAccountClick(account: Account.Personal) {
        analyticsEventHandler.send(AccountSettingsAnalyticEvents.ButtonEdit())
        router.push(AccountInnerRoute.EditAccount(account))
    }

    private fun onManageTokensClick(account: Account.CryptoPortfolio) {
        val route = ManageTokensFeatureEntry.ManageTokens(
            source = ManageTokensFeatureEntry.ManageTokens.Source.ACCOUNT,
            accountId = account.accountId,
        )
        analyticsEventHandler.send(
            AccountSettingsAnalyticEvents.ButtonManageTokens(account.derivationIndex?.value),
        )
        router.push(route)
    }

    private fun onArchiveAccountClick(account: Account.CryptoPortfolio) {
        val accountDerivation = account.derivationIndex?.value
        val event = AccountSettingsAnalyticEvents.ButtonArchiveAccount(accountDerivation)
        analyticsEventHandler.send(event)
        confirmArchiveDialog(account)
    }

    private fun confirmArchiveDialog(account: Account.CryptoPortfolio) {
        val secondAction = EventMessageAction(
            title = resourceReference(R.string.common_cancel),
            onClick = {
                val accountDerivation = account.derivationIndex?.value
                val event = AccountSettingsAnalyticEvents.ButtonCancelAccountArchivation(accountDerivation)
                analyticsEventHandler.send(event)
            },
        )
        val firstAction = EventMessageAction(
            title = resourceReference(R.string.account_details_archive_action),
            isWarning = true,
            onClick = { archiveCryptoPortfolio(account) },
        )
        val descriptionRes = if (account is Account.Joint) {
            R.string.account_details_archive_joint_description
        } else {
            R.string.account_details_archive_description
        }
        messageSender.send(
            DialogMessage(
                title = resourceReference(R.string.account_details_archive),
                message = resourceReference(descriptionRes),
                firstActionBuilder = { firstAction },
                secondActionBuilder = { secondAction },
            ),
        )
    }

    private fun archiveCryptoPortfolio(account: Account.CryptoPortfolio) = modelScope.launch {
        val accountDerivation = account.derivationIndex?.value
        val event = AccountSettingsAnalyticEvents.ButtonArchiveAccountConfirmation(accountDerivation)
        analyticsEventHandler.send(event)
        uiState.update { it.toggleProgress(true) }
        archiveCryptoPortfolioUseCase(accountId)
            .onLeft { error ->
                failedArchiveDialog(error, account)
                uiState.update { it.toggleProgress(false) }
            }
            .onRight {
                analyticsEventHandler.send(AccountSettingsAnalyticEvents.AccountArchived())
                val message = resourceReference(R.string.account_archive_success_message)
                messageSender.send(ToastMessage(message = message))
                router.pop()
            }
    }

    private fun failedArchiveDialog(error: ArchiveCryptoPortfolioUseCase.Error, account: Account.CryptoPortfolio) {
        val event = AccountSettingsAnalyticEvents.AccountError(
            source = AccountSettingsAnalyticEvents.Source.ARCHIVE,
            error = error.tag,
            accountDerivation = account.derivationIndex?.value,
        )
        analyticsEventHandler.send(event)
        val titleRes: Int
        val messageRes: Int
        when (error) {
            is ArchiveCryptoPortfolioUseCase.Error.CriticalTechError.AccountListRequirementsNotMet,
            is ArchiveCryptoPortfolioUseCase.Error.CriticalTechError.AccountNotFound,
            is ArchiveCryptoPortfolioUseCase.Error.CriticalTechError.AccountsNotCreated,
            is ArchiveCryptoPortfolioUseCase.Error.DataOperationFailed,
            -> {
                titleRes = R.string.common_something_went_wrong
                messageRes = R.string.account_generic_error_dialog_message
            }
            is ArchiveCryptoPortfolioUseCase.Error.ActiveReferralStatus -> {
                titleRes = R.string.account_could_not_archive_referral_program_title
                messageRes = R.string.account_could_not_archive_referral_program_message
            }
        }

        val dialogMessage = DialogMessage(
            title = resourceReference(titleRes),
            message = resourceReference(messageRes),
        )
        messageSender.send(dialogMessage)
    }

    private fun buildPersonalUI(account: Account.Personal): AccountDetailsUM {
        val archiveMode = when (account.isMainAccount) {
            true -> ArchiveMode.None
            false -> ArchiveMode.Available(
                onArchiveAccountClick = { onArchiveAccountClick(account) },
                isLoading = false,
            )
        }
        return AccountDetailsUM(
            title = resourceReference(R.string.account_details_title),
            accountName = account.accountName.toUM().value,
            accountSubtitle = resourceReference(R.string.account_form_name),
            accountIcon = CryptoPortfolioIconConverter.convert(account.icon),
            onCloseClick = { router.pop() },
            onAccountEditClick = { onEditAccountClick(account) },
            onManageTokensClick = { onManageTokensClick(account) },
            archiveMode = archiveMode,
            isManageTokensAvailable = isMultiCurrency,
        )
    }

    private fun buildJointUI(account: Account.Joint, status: AccountStatus.Joint?): AccountDetailsUM {
        val value = status?.value
        val isActive = value is JointAccountStatusValue.Active
        return AccountDetailsUM(
            title = resourceReference(R.string.common_joint_account),
            accountName = account.accountName.toUM().value,
            accountSubtitle = value.membersCount() ?: resourceReference(R.string.common_joint_account),
            isNameAboveSubtitle = true,
            accountIcon = CryptoPortfolioIconConverter.convert(account.icon),
            onCloseClick = { router.pop() },
            onAccountEditClick = null,
            onManageTokensClick = { onManageTokensClick(account) },
            archiveMode = ArchiveMode.Available(
                onArchiveAccountClick = { onArchiveAccountClick(account) },
                isLoading = false,
            ),
            isManageTokensAvailable = isActive && isMultiCurrency,
            requiredApprovals = value.toRequiredApprovalsUM(),
            members = value?.toMembersRowUM(onClick = { onMembersClick() }),
            networksInfo = if (isActive) {
                AccountDetailsUM.NetworksInfoUM(
                    text = resourceReference(R.string.account_details_joint_networks_info),
                    linkText = resourceReference(R.string.common_more_info),
                    onLinkClick = { bottomSheetNavigation.activate(AccountDetailsSheetConfig.SupportedNetworks) },
                )
            } else {
                null
            },
        )
    }

    private fun JointAccountStatusValue?.membersCount(): TextReference? {
        val total = when (this) {
            is JointAccountStatusValue.Pending -> totalMembers
            is JointAccountStatusValue.Confirming -> totalMembers
            is JointAccountStatusValue.Active -> totalMembers
            is JointAccountStatusValue.Error.Compromised -> totalMembers
            JointAccountStatusValue.Loading,
            JointAccountStatusValue.Error.Unavailable,
            JointAccountStatusValue.Error.NoAddress,
            null,
            -> return null
        }
        return pluralReference(
            id = R.plurals.joint_account_members_count,
            count = total,
            formatArgs = wrappedList(total),
        )
    }

    private fun JointAccountStatusValue?.toRequiredApprovalsUM(): AccountDetailsUM.RequiredApprovalsUM? {
        val (threshold, total) = when (this) {
            is JointAccountStatusValue.Pending -> threshold to totalMembers
            is JointAccountStatusValue.Confirming -> threshold to totalMembers
            is JointAccountStatusValue.Active -> threshold to totalMembers
            JointAccountStatusValue.Loading,
            is JointAccountStatusValue.Error,
            null,
            -> return null
        }
        return AccountDetailsUM.RequiredApprovalsUM(
            value = resourceReference(
                id = R.string.joint_account_invite_members_approvals_value,
                formatArgs = wrappedList(threshold, total),
            ),
            onInfoClick = {
                bottomSheetNavigation.activate(AccountDetailsSheetConfig.AboutSignatures(threshold, total))
            },
        )
    }

    private fun JointAccountStatusValue.toMembersRowUM(onClick: () -> Unit): AccountDetailsUM.MembersRowUM? {
        val progress = when (this) {
            is JointAccountStatusValue.Pending -> resourceReference(
                id = R.string.account_details_joint_members_joined,
                formatArgs = wrappedList(joinedMembers, totalMembers),
            )
            is JointAccountStatusValue.Confirming -> resourceReference(
                id = R.string.account_details_joint_members_confirmed,
                formatArgs = wrappedList(verifiedMembers, totalMembers),
            )
            is JointAccountStatusValue.Active -> null
            JointAccountStatusValue.Loading,
            is JointAccountStatusValue.Error,
            -> return null
        }
        return AccountDetailsUM.MembersRowUM(
            title = resourceReference(R.string.joint_account_members_title),
            progress = progress,
            onClick = onClick,
        )
    }

    private fun onMembersClick() {
        router.push(
            JointAccountFeatureEntry.JointAccountMembers(
                userWalletId = accountId.userWalletId,
                cryptoAccountId = accountId.value,
            ),
        )
    }

    private fun AccountDetailsUM.toggleProgress(isLoading: Boolean): AccountDetailsUM {
        val archiveMode = this.archiveMode as? ArchiveMode.Available ?: return this
        return this.copy(archiveMode = archiveMode.copy(isLoading = isLoading))
    }
}