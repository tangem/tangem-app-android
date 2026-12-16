package com.tangem.features.tangempay.withdraw.bank.amount.ui

import com.tangem.common.ui.account.AccountIconUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.withdraw.bank.amount.state.TangemPayBankWithdrawAmountUM
import com.tangem.features.tangempay.withdraw.bank.amount.state.TangemPayBankWithdrawAmountUM.AmountFieldUM
import com.tangem.features.tangempay.withdraw.bank.amount.state.TangemPayBankWithdrawAmountUM.PartnerDisclaimerUM
import com.tangem.features.tangempay.withdraw.bank.amount.state.TangemPayBankWithdrawAmountUM.RouteRowUM
import com.tangem.features.tangempay.withdraw.bank.amount.state.TangemPayBankWithdrawAmountUM.SheetUM
import com.tangem.features.tangempay.withdraw.bank.amount.state.TangemPayBankWithdrawAmountUM.SourceRowUM
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawFromUM
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawHeaderUM

internal object TangemPayBankWithdrawAmountPreviewData {

    private val header = BankWithdrawHeaderUM(
        title = resourceReference(R.string.tangempay_withdraw_hub_to_personal_account),
        subtitle = stringReference("1 of 5"),
        onCloseClick = {},
    )

    private val from = BankWithdrawFromUM(
        title = resourceReference(R.string.tangempay_payment_account),
        icon = AccountIconUM.Payment,
    )

    private val amount = AmountFieldUM(
        value = "500",
        decimals = 2,
        currencyCode = "USD",
        currencySymbol = "$",
        error = null,
        onValueChange = {},
    )

    private val source = SourceRowUM(
        icon = CurrencyIconState.Loading,
        symbol = "USDC",
        subtitle = stringReference("Polygon · $2,325.55"),
        onMaxClick = {},
        onClick = {},
    )

    private val route = RouteRowUM(
        rail = BankRail.ACH,
        title = resourceReference(R.string.tangempay_bank_transfer_fee_ach),
        eta = stringReference("1–3 business days"),
        fee = "$1",
        onClick = {},
    )

    private val moneyAccountFrom = BankWithdrawFromUM(
        title = resourceReference(R.string.money_account_main_name),
        icon = AccountIconUM.Money(MoneyAccountCurrency.USD),
    )

    val empty = TangemPayBankWithdrawAmountUM.Content(
        header = header,
        from = from,
        amount = amount.copy(value = ""),
        source = source,
        route = route,
        isContinueEnabled = false,
        sheet = SheetUM.Hidden,
        partnerDisclaimer = null,
        onBackClick = {},
        onContinueClick = {},
    )

    val content = TangemPayBankWithdrawAmountUM.Content(
        header = header,
        from = from,
        amount = amount,
        source = source,
        route = route,
        isContinueEnabled = true,
        sheet = SheetUM.Hidden,
        partnerDisclaimer = null,
        onBackClick = {},
        onContinueClick = {},
    )

    val contentWithError = content.copy(
        amount = amount.copy(
            value = "0.5",
            error = stringReference("Please set amount from $1 to $10,000"),
        ),
        isContinueEnabled = false,
    )

    val moneyAccount = content.copy(
        from = moneyAccountFrom,
        source = source.copy(onClick = null),
    )

    private val eurAccountFrom = BankWithdrawFromUM(
        title = resourceReference(R.string.money_account_eur_main_name),
        icon = AccountIconUM.Money(MoneyAccountCurrency.EUR),
    )

    val eurAccount = content.copy(
        from = eurAccountFrom,
        amount = amount.copy(currencyCode = "EUR", currencySymbol = "€"),
        source = source.copy(onClick = null),
        route = route.copy(
            rail = BankRail.SEPA,
            title = stringReference("SEPA"),
            eta = stringReference("1-3 business days"),
            onClick = null,
        ),
        partnerDisclaimer = PartnerDisclaimerUM(onLinkClick = {}),
    )

    val loading = TangemPayBankWithdrawAmountUM.Loading(
        header = header,
        from = moneyAccountFrom,
        currencySymbol = "$",
        partnerDisclaimer = null,
        onBackClick = {},
    )

    val eurAccountLoading = loading.copy(
        from = eurAccountFrom,
        currencySymbol = "€",
        partnerDisclaimer = PartnerDisclaimerUM(onLinkClick = {}),
    )

    val feeUnreachable = TangemPayBankWithdrawAmountUM.Unreachable(
        header = header,
        onRetryClick = {},
        onBackClick = {},
    )
}