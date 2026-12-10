package com.tangem.features.moneyaccount.details

import androidx.annotation.StringRes
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.formatStyled
import com.tangem.core.ui.format.bigdecimal.getJavaCurrencyByCode
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_document_20
import com.tangem.core.ui.res.generated.icons.ic_error_20
import com.tangem.core.ui.res.generated.icons.ic_mail_20
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.features.moneyaccount.details.impl.R
import com.tangem.features.tangempay.TangemPayConstants
import com.tangem.features.tangempay.common.kyc.createKycAdditionalInfoBannerState
import kotlinx.collections.immutable.persistentListOf

@Suppress("LongParameterList")
internal class MoneyAccountDetailsStateFactory(
    private val onAddFundsClick: () -> Unit,
    private val onSendClick: () -> Unit,
    private val onMenuClick: () -> Unit,
    private val onTermsClick: () -> Unit,
    private val onDocumentClick: (url: String) -> Unit,
    private val onSupportClick: () -> Unit,
    private val onBackClick: () -> Unit,
    private val onRefresh: () -> Unit,
    private val onTxHistoryReload: () -> Unit,
    private val onRenewSession: () -> Unit,
    private val onProvideKycInformationClick: () -> Unit,
    private val accountCurrency: MoneyAccountCurrency,
    private val isColdWallet: Boolean,
) {
    fun createInitialState(): MoneyAccountDetailsUM = MoneyAccountDetailsUM(
        title = resourceReference(
            when (accountCurrency) {
                MoneyAccountCurrency.USD -> R.string.virtual_account_title
                MoneyAccountCurrency.EUR -> R.string.money_account_eur_main_name
            },
        ),
        subtitle = resourceReference(
            when (accountCurrency) {
                MoneyAccountCurrency.USD -> R.string.tangempay_usdc_on_polygon_network
                MoneyAccountCurrency.EUR -> R.string.tangempay_eurc_on_base_network
            },
        ),
        balance = MoneyAccountBalanceBlockState.Loading,
        isBalanceHidden = false,
        isBalanceUnavailable = false,
        messageBanner = null,
        kycAdditionalInfoBanner = null,
        menuItems = persistentListOf(

            MoneyAccountMenuItemUM(
                title = resourceReference(R.string.tangempay_pay_support),
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_mail_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
                onClick = onSupportClick,
            ),
        ),
        onMenuClick = onMenuClick,
        onBackClick = onBackClick,
        onAddFundsClick = onAddFundsClick,
        onSendClick = onSendClick,
        isAddFundsEnabled = true,
        isSendEnabled = true,
        txHistoryCurrency = null,
        yieldSupplyCurrency = null,
        pendingWithdrawalsProductInstanceId = null,
        pullToRefreshConfig = PullToRefreshConfig(isRefreshing = false, onRefresh = { onRefresh() }),
        onTxHistoryReloadClick = onTxHistoryReload,
    )

    private fun createDocumentMenuItems(): Array<MoneyAccountMenuItemUM> = when (accountCurrency) {
        MoneyAccountCurrency.USD -> arrayOf(
            createDocumentMenuItem(title = R.string.money_account_menu_item_terms, onClick = onTermsClick),
        )
        MoneyAccountCurrency.EUR -> arrayOf(
            createDocumentMenuItem(title = R.string.common_terms_of_use) {
                onDocumentClick(TangemPayConstants.MOONPAY_TERMS_URL)
            },
            createDocumentMenuItem(title = R.string.common_privacy_policy) {
                onDocumentClick(TangemPayConstants.MOONPAY_PRIVACY_POLICY_URL)
            },
        )
    }

    private fun createDocumentMenuItem(@StringRes title: Int, onClick: () -> Unit) = MoneyAccountMenuItemUM(
        title = resourceReference(title),
        icon = TangemIconUM.Icon(
            imageVector = Icons.ic_document_20,
            tintReference = { TangemTheme.colors3.icon.primary },
        ),
        onClick = onClick,
    )

    fun createAccountState(
        prevState: MoneyAccountDetailsUM,
        account: MoneyAccountStatusValue.Account,
    ): MoneyAccountDetailsUM {
        val balance = account.balance
        val isActionAvailable = account.error == null && balance != null
        return prevState.copy(
            balance = if (balance == null) {
                MoneyAccountBalanceBlockState.Unavailable
            } else {
                val currency = getJavaCurrencyByCode(balance.currencyCode)
                MoneyAccountBalanceBlockState.Content(
                    fiatBalance = balance.displayedAmount.formatStyled {
                        fiat(
                            fiatCurrencyCode = currency.currencyCode,
                            fiatCurrencySymbol = currency.symbol,
                            spanStyleReference = { TangemTheme.typography3.heading.medium.toSpanStyle() },
                        )
                    },
                    isBalanceFlickering = account.source == StatusSource.CACHE,
                )
            },
            txHistoryCurrency = account.cryptoCurrency,
            yieldSupplyCurrency = account.cryptoCurrency.takeIf { accountCurrency == MoneyAccountCurrency.USD },
            pendingWithdrawalsProductInstanceId = (account as? MoneyAccountStatusValue.Account.Active)
                ?.productInstanceId
                ?.takeIf { accountCurrency == MoneyAccountCurrency.EUR },
            isBalanceUnavailable = account.isBalanceUnavailable,
            isAddFundsEnabled = isActionAvailable,
            isSendEnabled = isActionAvailable,
            messageBanner = when {
                account.error == MoneyAccountStatusValue.Error.NotSynced -> createRenewSessionBanner()
                account.hasBalanceUnavailableBanner -> createBalanceUnavailableBanner()
                else -> null
            },
            kycAdditionalInfoBanner = createKycAdditionalInfoBannerState(onProvideKycInformationClick)
                .takeIf { account.isKycAdditionalInfoRequired },
        )
    }

    private fun createRenewSessionBanner() = TangemMessageBanner.State(
        title = resourceReference(R.string.tangempay_sync_needed_title),
        variant = TangemMessageBanner.Variant.Error,
        description = resourceReference(R.string.tangempay_sync_needed_body),
        secondaryButton = TangemMessageBanner.Button(
            text = resourceReference(R.string.tangempay_sync_needed_button),
            onClick = onRenewSession,
            iconEnd = TangemIconUM.Icon(
                iconRes = R.drawable.ic_tangem_24,
                tintReference = { TangemTheme.colors3.icon.primary },
            ).takeIf { isColdWallet },
        ),
    )

    private fun createBalanceUnavailableBanner() = TangemMessageBanner.State(
        title = resourceReference(R.string.money_account_balance_unavailable_title),
        variant = TangemMessageBanner.Variant.Error,
        description = resourceReference(R.string.money_account_balance_unavailable_description),
        iconEnd = TangemIconUM.Icon(
            imageVector = Icons.ic_error_20,
            tintReference = { TangemTheme.colors3.icon.primary },
        ),
    )
}

internal val MoneyAccountStatusValue.Account.isBalanceUnavailable: Boolean
    get() = when (error) {
        null, MoneyAccountStatusValue.Error.NotSynced -> balance == null
        MoneyAccountStatusValue.Error.Unavailable, MoneyAccountStatusValue.Error.ExposedDevice -> true
    }

internal val MoneyAccountStatusValue.Account.hasBalanceUnavailableBanner: Boolean
    get() = isBalanceUnavailable && error != MoneyAccountStatusValue.Error.NotSynced

internal val MoneyAccountStatusValue.Account.isKycAdditionalInfoRequired: Boolean
    get() = when (this) {
        is MoneyAccountStatusValue.Account.Active -> isKycAdditionalInfoRequired
    }