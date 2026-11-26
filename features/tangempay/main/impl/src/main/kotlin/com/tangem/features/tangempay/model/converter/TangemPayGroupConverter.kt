package com.tangem.features.tangempay.model.converter

import com.tangem.core.ui.R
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
        moneyStatus: AccountStatus.Money?,
        tangemPayMainUM: TangemPayMainUM,
    ): TangemPayGroupUM {
        if (paymentStatus == null || moneyStatus == null) {
            return TangemPayGroupUM.Hidden
        }
        if (tangemPayMainUM is TangemPayMainUM.Empty || moneyStatus.value.isHiddenOnMain()) {
            return TangemPayGroupUM.Hidden
        }

        val groupAccountId = paymentStatus.account.accountId
        val isExpanded = expandedAccounts.contains(groupAccountId)
        val paymentBalance = paymentStatus.value.availableBalance()
        val moneyBalance = moneyStatus.value.availableBalance()
        val balances = listOfNotNull(paymentBalance, moneyBalance)
        val isActionRequired = tangemPayMainUM.isActionRequired() || moneyStatus.value.isActionRequired()

        return TangemPayGroupUM.Content(
            id = "TangemPayGroup",
            title = resourceReference(R.string.tangempay_main_group_title),
            label = if (isActionRequired) {
                resourceReference(R.string.tangempay_action_required_title)
            } else {
                pluralReference(
                    id = R.plurals.tangempay_main_group_subtitle,
                    count = 2,
                    formatArgs = wrappedList(2),
                )
            },
            balance = if (balances.isEmpty()) null else formatUsd(balances.fold(BigDecimal.ZERO, BigDecimal::add)),
            balanceCaption = stringReference(USD_CURRENCY_CODE),
            isBalanceFlickering = paymentStatus.value.isRefreshing() || moneyStatus.value.isRefreshing(),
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

    private fun MoneyAccountStatusValue.availableBalance(): BigDecimal? = when (this) {
        is MoneyAccountStatusValue.Account.Active -> balance?.cryptoAmount
        else -> null
    }

    private fun TangemPayMainUM.isActionRequired(): Boolean = this is TangemPayMainUM.Content && isActionRequired

    private fun MoneyAccountStatusValue.isHiddenOnMain(): Boolean =
        this is MoneyAccountStatusValue.Empty || this is MoneyAccountStatusValue.Error.ExposedDevice

    private fun MoneyAccountStatusValue.isActionRequired(): Boolean =
        this is MoneyAccountStatusValue.Account.Active && isKycAdditionalInfoRequired

    private fun PaymentAccountStatusValue.isRefreshing(): Boolean =
        this is PaymentAccountStatusValue.Loading || source == StatusSource.CACHE

    private fun MoneyAccountStatusValue.isRefreshing(): Boolean = source == StatusSource.CACHE

    private companion object {
        const val USD_CURRENCY_CODE = "USD"
    }
}