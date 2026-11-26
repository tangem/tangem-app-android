package com.tangem.feature.walletsettings.utils

import com.tangem.common.ui.account.AccountCollectiblesItemUMConverter
import com.tangem.common.ui.account.AccountJointItemUMConverter
import com.tangem.common.ui.account.AccountPortfolioItemUMConverter
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.components.block.model.BlockUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.JointAccountStatusValue
import com.tangem.domain.models.account.isShown
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.domain.wallets.extension.isAccountsSupported
import com.tangem.feature.walletsettings.component.WalletSettingsComponent
import com.tangem.feature.walletsettings.entity.WalletSettingsAccountsUM
import com.tangem.feature.walletsettings.entity.WalletSettingsAccountsUM.Footer.AddAccountUM
import com.tangem.feature.walletsettings.impl.R
import com.tangem.features.account.AccountFeatureEntry
import com.tangem.features.jointaccount.JointAccountFeatureToggles
import com.tangem.features.jointaccount.compromised.JointAccountCompromisedAlert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class AccountItemsDelegate @Inject constructor(
    paramsContainer: ParamsContainer,
    private val messageSender: UiMessageSender,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val accountListSortingSaver: AccountListSortingSaver,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val jointAccountFeatureToggles: JointAccountFeatureToggles,
    private val jointAccountCompromisedAlert: JointAccountCompromisedAlert,
) {

    private val userWalletId = paramsContainer.require<WalletSettingsComponent.Params>().userWalletId

    fun isAccountsSupported(wallet: UserWallet) = wallet.isAccountsSupported

    fun loadAccount(
        wallet: UserWallet,
        onAddAccountClick: (isAddCryptoAccountEnabled: Boolean, isAddJointAccountEnabled: Boolean) -> Unit,
        pushRoute: (FeatureEntry) -> Unit,
    ): Flow<List<WalletSettingsAccountsUM>> {
        if (!isAccountsSupported(wallet)) return flowOf(emptyList())

        return combine(
            flow = singleAccountStatusListSupplier(userWalletId),
            flow2 = getSelectedAppCurrencyUseCase.invokeOrDefault(),
            flow3 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
            flow4 = accountListSortingSaver.accountsOrderFlow,
        ) { accountStatusList, appCurrency, isBalanceHidden, accountsOrder ->
            buildUiList(
                accountStatusList = accountStatusList,
                appCurrency = appCurrency,
                isBalanceHidden = isBalanceHidden,
                accountsOrder = accountsOrder,
                onAddAccountClick = onAddAccountClick,
                pushRoute = pushRoute,
            )
        }
    }

    private fun buildUiList(
        accountStatusList: AccountStatusList,
        appCurrency: AppCurrency,
        isBalanceHidden: Boolean,
        accountsOrder: List<AccountId>?,
        onAddAccountClick: (isAddCryptoAccountEnabled: Boolean, isAddJointAccountEnabled: Boolean) -> Unit,
        pushRoute: (FeatureEntry) -> Unit,
    ): List<WalletSettingsAccountsUM> = buildList {
        fun AccountStatus.CryptoPortfolio.mapCryptoPortfolio(): WalletSettingsAccountsUM {
            val accountItemUM = AccountPortfolioItemUMConverter(
                onClick = {
                    analyticsEventHandler.send(WalletSettingsAnalyticEvents.ButtonOpenExistingAccount())
                    pushRoute(AccountFeatureEntry.AccountDetails(this.account))
                },
                appCurrency = appCurrency,
                accountBalance = this.tokenList.totalFiatBalance,
                isBalanceHidden = isBalanceHidden,
            ).convert(account)
            return WalletSettingsAccountsUM.Account(state = accountItemUM)
        }

        fun AccountStatus.Joint.mapJoint(): WalletSettingsAccountsUM {
            val isCompromised = value is JointAccountStatusValue.Error.Compromised
            val accountItemUM = AccountJointItemUMConverter(
                onClick = {
                    if (isCompromised) {
                        jointAccountCompromisedAlert.show(userWalletId = userWalletId)
                    } else {
                        analyticsEventHandler.send(WalletSettingsAnalyticEvents.ButtonOpenExistingAccount())
                        pushRoute(AccountFeatureEntry.AccountDetails(this.account))
                    }
                },
                appCurrency = appCurrency,
                accountBalance = jointBalance(),
                isBalanceHidden = isBalanceHidden,
                isCompromised = isCompromised,
            ).convert(account)
            return WalletSettingsAccountsUM.JointAccount(state = accountItemUM)
        }

        fun AccountStatus.Collectibles.mapCollectibles(): WalletSettingsAccountsUM {
            val accountItemUM = AccountCollectiblesItemUMConverter(
                appCurrency = appCurrency,
                isBalanceHidden = isBalanceHidden,
            ).convert(this)

            return WalletSettingsAccountsUM.CollectiblesAccount(state = accountItemUM)
        }

        val accounts = accountStatusList.accountStatuses.filterIsInstance<AccountStatus.Personal>()
        val jointAccounts = accountStatusList.accountStatuses.filterIsInstance<AccountStatus.Joint>()

        val header = WalletSettingsAccountsUM.Header(
            id = "accounts_header",
            text = resourceReference(R.string.common_accounts),
        )

        val accountItems = accountStatusList.accountStatuses.mapNotNull { status ->
            when (status) {
                is AccountStatus.Personal -> status.mapCryptoPortfolio()
                is AccountStatus.Joint -> status.mapJoint()
                is AccountStatus.Collectibles -> status.takeIf { it.value.isShown }?.mapCollectibles()
                else -> null
            }
        }

        add(header)
        addAll(accountItems.applySortingOrder(order = accountsOrder))

        val isAddCryptoAccountEnabled = accounts.size < AccountList.MAX_CRYPTO_PORTFOLIO_ACCOUNTS_COUNT
        val isAddJointAccountEnabled = jointAccountFeatureToggles.isJointAccountEnabled &&
            jointAccounts.size < AccountList.MAX_JOINT_ACCOUNTS_COUNT
        val isAddAccountEnabled = isAddCryptoAccountEnabled || isAddJointAccountEnabled
        val shouldShowDescription = accountItems.size > 1
        val isArchivedAccountsEnabled = accounts.size != accountStatusList.totalAccounts ||
            jointAccounts.size != accountStatusList.totalJointAccounts

        val footer = WalletSettingsAccountsUM.Footer(
            id = "accounts_footer",
            addAccount = AddAccountUM(
                title = resourceReference(R.string.account_form_title_create),
                isAddAccountEnabled = isAddAccountEnabled,
                onAddAccountClick = {
                    if (isAddAccountEnabled) {
                        analyticsEventHandler.send(
                            WalletSettingsAnalyticEvents.ButtonAddAccount(
                                source = AnalyticsParam.ScreensSources.Settings,
                            ),
                        )
                        onAddAccountClick(isAddCryptoAccountEnabled, isAddJointAccountEnabled)
                    } else {
                        canNotAddAccountDialog()
                    }
                },
            ),
            archivedAccounts = if (isArchivedAccountsEnabled) {
                BlockUM(
                    text = resourceReference(R.string.account_archived_accounts),
                    iconRes = R.drawable.ic_archive_24,
                    onClick = {
                        analyticsEventHandler.send(WalletSettingsAnalyticEvents.ButtonArchivedAccounts())
                        pushRoute(AccountFeatureEntry.ArchivedAccountList(userWalletId))
                    },
                )
            } else {
                null
            },
            shouldShowDescription = shouldShowDescription,
            description = resourceReference(R.string.account_reorder_description),
        )

        add(footer)
    }

    private fun List<WalletSettingsAccountsUM>.applySortingOrder(
        order: List<AccountId>?,
    ): List<WalletSettingsAccountsUM> {
        if (order == null) return this

        val positionByAccountId = order.withIndex().associate { it.value.value to it.index }
        return this.sortedBy { positionByAccountId[it.id] ?: Int.MAX_VALUE }
    }

    private fun AccountStatus.Joint.jointBalance(): TotalFiatBalance = when (value) {
        is JointAccountStatusValue.Loading -> TotalFiatBalance.Loading
        is JointAccountStatusValue.Error -> TotalFiatBalance.Failed
        else -> tokenList.totalFiatBalance
    }

    fun canNotAddAccountDialog() {
        val firstAction = EventMessageAction(
            title = resourceReference(R.string.common_got_it),
            onClick = { },
        )
        messageSender.send(
            DialogMessage(
                title = resourceReference(R.string.account_add_limit_dialog_title),
                message = resourceReference(
                    id = R.string.account_add_limit_dialog_description,
                    formatArgs = wrappedList(AccountList.MAX_CRYPTO_PORTFOLIO_ACCOUNTS_COUNT.toString()),
                ),
                firstActionBuilder = { firstAction },
            ),
        )
    }
}