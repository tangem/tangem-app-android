package com.tangem.feature.wallet.presentation.wallet.subscribers

import com.tangem.common.ui.tokens.TokenConverterParams
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.jointaccount.model.JointPendingOperation
import com.tangem.domain.models.account.AccountId
import com.tangem.feature.wallet.child.wallet.model.intents.WalletClickIntents
import com.tangem.feature.wallet.presentation.account.AccountDependencies
import com.tangem.feature.wallet.presentation.wallet.state.WalletStateController
import com.tangem.feature.wallet.presentation.wallet.state.transformers.SetTokenListTransformer
import com.tangem.features.earn.api.overview.EarnOverviews
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.math.BigDecimal

/**
 * Basic implementation of [WalletSubscriber] for wallet with accounts.
 *
[REDACTED_AUTHOR]
 */
internal abstract class BasicAccountListSubscriber : BasicWalletSubscriber() {

    abstract val accountDependencies: AccountDependencies
    abstract val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase
    abstract val stateController: WalletStateController
    abstract val clickIntents: WalletClickIntents

    override val singleAccountStatusListSupplier: SingleAccountStatusListSupplier
        get() = accountDependencies.singleAccountStatusListSupplier

    protected fun getAppCurrencyFlow(): Flow<AppCurrency> {
        return getSelectedAppCurrencyUseCase.invokeOrDefault()
            .distinctUntilChanged()
    }

    protected fun updateState2(
        accountList: AccountStatusList,
        appCurrency: AppCurrency,
        expandedAccounts: Set<AccountId>,
        isAccountMode: Boolean,
        yieldSupplyApyMap: Map<String, BigDecimal> = emptyMap(),
        earnOverviews: EarnOverviews = EarnOverviews.Empty,
        shouldShowMainPromo: Boolean = false,
        isHotBackedUp: Boolean? = null,
        jointPendingOperations: List<JointPendingOperation> = emptyList(),
    ) {
        val walletFeatureToggles = accountDependencies.walletFeatureToggles
        stateController.update(
            SetTokenListTransformer(
                params = TokenConverterParams.Account(accountList, expandedAccounts),
                userWallet = userWallet,
                appCurrency = appCurrency,
                clickIntents = clickIntents,
                yieldSupplyApyMap = yieldSupplyApyMap,
                earnOverviews = earnOverviews,
                shouldShowMainPromo = shouldShowMainPromo,
                isAccountsModeEnabled = isAccountMode,
                isHotBackedUp = isHotBackedUp,
                jointPendingOperations = jointPendingOperations,
                isRedesignedAccountRowsEnabled = walletFeatureToggles.isRedesignedAccountRowsEnabled,
                isRedesignedTokenRowsEnabled = walletFeatureToggles.isRedesignedTokenRowsEnabled,
                isTangemPayGroupEnabled = walletFeatureToggles.isTangemPayGroupEnabled,
                isMoneyAccountYieldModeEnabled = accountDependencies.moneyAccountFeatureToggles.isYieldModeEnabled,
            ),
        )
    }
}