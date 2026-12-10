package com.tangem.features.tangempay.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.getJavaCurrencyByCode
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.features.tangempay.ui.state.TangemPayGroupUM
import com.tangem.features.tangempay.entity.TangemPayMainUM
import java.math.BigDecimal

internal class TangemPayGroupConverter(
    private val expandedAccounts: Set<AccountId>,
    private val intents: TangemPayMainBlockIntents,
) {

    fun convert(
        paymentStatus: AccountStatus.Payment?,
        moneyStatuses: List<AccountStatus.Money>,
        tangemPayMainUM: TangemPayMainUM,
    ): TangemPayGroupUM {
        val visibleMoneyStatuses = moneyStatuses.filterNot { it.value.isHiddenOnMain() }

        if (paymentStatus == null || visibleMoneyStatuses.isEmpty() || tangemPayMainUM is TangemPayMainUM.Empty) {
            return TangemPayGroupUM.Hidden
        }

        val groupAccountId = paymentStatus.account.accountId
        val isExpanded = expandedAccounts.contains(groupAccountId)

        val moneyUsdBalances = visibleMoneyStatuses
            .mapNotNull { it.activeBalance() }
            .map { (currency, balance) -> balance.toUsd(currency) }

        val balances = listOfNotNull(paymentStatus.value.availableBalance()) + moneyUsdBalances.filterNotNull()

        val shouldShowBalance = balances.isNotEmpty() && moneyUsdBalances.none { it == null }

        val isActionRequired = tangemPayMainUM.isActionRequired() ||
            visibleMoneyStatuses.any { it.value.isActionRequired() }

        return TangemPayGroupUM.Content(
            id = "TangemPayGroup",
            title = resourceReference(R.string.tangempay_main_group_title),
            label = if (isActionRequired) {
                resourceReference(R.string.tangempay_action_required_title)
            } else {
                val accountsCount = 1 + visibleMoneyStatuses.size
                pluralReference(
                    id = R.plurals.tangempay_main_group_subtitle,
                    count = accountsCount,
                    formatArgs = wrappedList(accountsCount),
                )
            },
            balance = if (shouldShowBalance) formatUsd(balances.fold(BigDecimal.ZERO, BigDecimal::add)) else null,
            balanceCaption = stringReference(USD_CURRENCY_CODE),
            isBalanceFlickering = paymentStatus.value.isRefreshing() ||
                visibleMoneyStatuses.any { it.value.isRefreshing() },
            isExpanded = isExpanded,
            isActionRequired = isActionRequired,
            onClick = { intents.onGroupClick(accountId = groupAccountId, isExpanded = isExpanded) },
        )
    }

    private fun formatUsd(amount: BigDecimal): TextReference {
        val currency = getJavaCurrencyByCode(USD_CURRENCY_CODE)
        return stringReference(
            amount.format {
                fiat(
                    fiatCurrencyCode = currency.currencyCode,
                    fiatCurrencySymbol = currency.symbol,
                )
            },
        )
    }

    private fun PaymentAccountStatusValue.availableBalance(): BigDecimal? = when (this) {
        is PaymentAccountStatusValue.Loaded -> balance?.fiatBalance?.availableBalance
        is PaymentAccountStatusValue.Deactivated -> balance?.fiatBalance?.availableBalance
        else -> null
    }

    private fun AccountStatus.Money.activeBalance(): Pair<MoneyAccountCurrency, MoneyAccountStatusValue.Balance>? {
        val balance = (value as? MoneyAccountStatusValue.Account.Active)?.balance ?: return null
        return account.currency to balance
    }

    private fun MoneyAccountStatusValue.Balance.toUsd(currency: MoneyAccountCurrency): BigDecimal? = when (currency) {
        MoneyAccountCurrency.USD -> cryptoAmount
        MoneyAccountCurrency.EUR -> fiatRateUSD?.takeIf { it.signum() > 0 }?.let(cryptoAmount::multiply)
    }

    private fun TangemPayMainUM.isActionRequired(): Boolean = this is TangemPayMainUM.Content && isActionRequired

    private fun MoneyAccountStatusValue.isActionRequired(): Boolean = when (this) {
        is MoneyAccountStatusValue.Account.Active -> isKycAdditionalInfoRequired
        is MoneyAccountStatusValue.Onboarding.ActionRequired -> true
        else -> false
    }

    private fun PaymentAccountStatusValue.isRefreshing(): Boolean =
        this is PaymentAccountStatusValue.Loading || source == StatusSource.CACHE

    private fun MoneyAccountStatusValue.isRefreshing(): Boolean = source == StatusSource.CACHE

    private companion object {
        const val USD_CURRENCY_CODE = "USD"
    }
}

internal fun MoneyAccountStatusValue.isHiddenOnMain(): Boolean =
    this is MoneyAccountStatusValue.Empty || this is MoneyAccountStatusValue.Error

internal fun List<AccountStatus.Money>.toMainCurrencies(): List<MoneyAccountCurrency> =
    filterNot { it.value.isHiddenOnMain() }
        .sortedBy { it.value is MoneyAccountStatusValue.Onboarding.NotStarted }
        .map { it.account.currency }