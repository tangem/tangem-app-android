package com.tangem.features.tangempay.withdraw.bank.preview.ui

import com.tangem.common.ui.account.AccountIconUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawFromUM
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawHeaderUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.AmountCardUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.CancelTransferUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.ConversionUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.DetailRowUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.FeeRowUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.FeesUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.PoweredByUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RateLockUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RecipientCardUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RouteUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.TransferUM
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

internal object TangemPayBankWithdrawPreviewData {

    private val header = BankWithdrawHeaderUM(
        title = resourceReference(R.string.tangempay_withdraw_bank_confirm_title),
        subtitle = null,
        onCloseClick = {},
    )

    private val transfer = TransferUM(
        amount = AmountCardUM(
            from = BankWithdrawFromUM(
                title = resourceReference(R.string.tangempay_payment_account),
                icon = AccountIconUM.Payment,
            ),
            balance = "$2,130.88",
            amount = "$500",
            icon = CurrencyIconState.Loading,
            symbol = "USDC",
            onClick = {},
        ),
        route = RouteUM(
            rail = BankRail.ACH,
            title = resourceReference(R.string.tangempay_bank_transfer_fee_ach),
            eta = stringReference("1–3 business days"),
            fee = "$1",
        ),
        conversion = null,
        exchangeRate = null,
        fees = null,
        sendingSummary = stringReference("You are sending $501 including a ACH fee of $1"),
    )

    private val accountCard = persistentListOf(
        DetailRowUM(label = BankWithdrawFormField.AccountNumber.label, value = "0000000000"),
        DetailRowUM(label = BankWithdrawFormField.RoutingNumber.label, value = "021000021"),
    )

    private val personCard = persistentListOf(
        DetailRowUM(label = BankWithdrawFormField.FirstName.label, value = "Saburo"),
        DetailRowUM(label = BankWithdrawFormField.LastName.label, value = "Arasaka"),
        DetailRowUM(label = BankWithdrawFormField.Country.label, value = "United States"),
        DetailRowUM(label = BankWithdrawFormField.Region.label, value = "California"),
        DetailRowUM(label = BankWithdrawFormField.City.label, value = "Night City"),
        DetailRowUM(label = BankWithdrawFormField.AddressLine1.label, value = "Megatower H10, 322F"),
        DetailRowUM(label = BankWithdrawFormField.PostalCode.label, value = "90001"),
    )

    private val businessCard = persistentListOf(
        DetailRowUM(label = BankWithdrawFormField.BusinessName.label, value = "Arasaka Corporation"),
        DetailRowUM(label = BankWithdrawFormField.Country.label, value = "United States"),
        DetailRowUM(label = BankWithdrawFormField.Region.label, value = "California"),
        DetailRowUM(label = BankWithdrawFormField.City.label, value = "Night City"),
        DetailRowUM(label = BankWithdrawFormField.AddressLine1.label, value = "Megatower H10, 322F"),
        DetailRowUM(label = BankWithdrawFormField.PostalCode.label, value = "90001"),
    )

    private val bankCard = persistentListOf(
        DetailRowUM(label = BankWithdrawFormField.BankName.label, value = "Arasaka Bank"),
        DetailRowUM(label = BankWithdrawFormField.BankRegion.label, value = "California"),
        DetailRowUM(label = BankWithdrawFormField.BankCity.label, value = "Night City"),
        DetailRowUM(label = BankWithdrawFormField.BankAddressLine1.label, value = "Ebunike st., 32A"),
        DetailRowUM(label = BankWithdrawFormField.BankPostalCode.label, value = "90002"),
    )

    val summary = TangemPayBankWithdrawPreviewUM.Summary(
        header = header,
        transfer = transfer,
        recipientCards = persistentListOf(
            RecipientCardUM(rows = accountCard, onClick = {}),
            RecipientCardUM(rows = personCard, onClick = {}),
            RecipientCardUM(rows = bankCard, onClick = {}),
        ),
        isSending = false,
        isSendEnabled = true,
        sendText = resourceReference(R.string.common_send),
        isColdWallet = true,
        onBackClick = {},
        onCloseClick = {},
        onSendClick = {},
    )

    val summaryBusiness = summary.copy(
        recipientCards = persistentListOf(
            RecipientCardUM(rows = accountCard, onClick = {}),
            RecipientCardUM(rows = businessCard, onClick = {}),
            RecipientCardUM(rows = bankCard, onClick = {}),
        ),
    )

    /** A saved recipient's cards are not editable here, so they carry no [RecipientCardUM.onClick]. */
    val summarySavedRecipient = summary.copy(
        recipientCards = summary.recipientCards.map { it.copy(onClick = null) }.toImmutableList(),
    )

    /** A hot wallet signs without a card, so Send drops the Tangem logo. */
    val summaryHotWallet = summary.copy(isColdWallet = false)

    val summaryMoneyAccount = summary.copy(
        transfer = transfer.copy(
            amount = transfer.amount.copy(
                from = BankWithdrawFromUM(
                    title = resourceReference(R.string.money_account_main_name),
                    icon = AccountIconUM.Money(MoneyAccountCurrency.USD),
                ),
            ),
            route = transfer.route.copy(fee = "~$1.03"),
            fees = FeesUM(
                rows = persistentListOf(
                    FeeRowUM(label = resourceReference(R.string.tangempay_bank_transfer_fee_ach), value = "$1"),
                    FeeRowUM(label = stringReference("Polygon network"), value = "~$0.03"),
                ),
                total = "~$1.03",
            ),
            sendingSummary = stringReference("Fees include ACH service charge and estimated network fee"),
        ),
        sendText = stringReference("Send $501.03"),
    )

    private val speiConversion = ConversionUM(
        rate = "1 USD = 18.7 MXN",
        recipientGets = "MX$9,350",
        rateLock = RateLockUM.Countdown(text = stringReference("Rate lock for 14:28")),
    )

    private val speiFees = FeesUM(
        rows = persistentListOf(
            FeeRowUM(label = stringReference("SPEI $0.50 + 1%"), value = "$5.56"),
            FeeRowUM(label = stringReference("Polygon network"), value = "~$0.01"),
        ),
        total = "~$5.57",
    )

    val summarySpeiQuoted = summaryMoneyAccount.copy(
        transfer = requireNotNull(summaryMoneyAccount.transfer).copy(
            route = RouteUM(
                rail = BankRail.SPEI,
                title = stringReference("SPEI"),
                eta = resourceReference(R.string.tangempay_withdraw_bank_eta_within_minutes),
                fee = "~$5.57",
            ),
            conversion = speiConversion,
            fees = speiFees,
            sendingSummary = stringReference("Fees include SPEI service charge and estimated network fee"),
        ),
        recipientCards = persistentListOf(
            RecipientCardUM(
                rows = persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.Clabe.label, value = "646180110400000007"),
                ),
                onClick = {},
            ),
            RecipientCardUM(
                rows = persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.FirstName.label, value = "Juan Martin"),
                    DetailRowUM(label = BankWithdrawFormField.LastName.label, value = "Pérez Lopes"),
                ),
                onClick = {},
            ),
        ),
        sendText = stringReference("Send $505.57"),
    )

    val summarySpeiQuoteLoading = summarySpeiQuoted.copy(
        transfer = requireNotNull(summarySpeiQuoted.transfer).let { transfer ->
            transfer.copy(
                route = transfer.route.copy(fee = null),
                conversion = speiConversion.copy(
                    rate = null,
                    recipientGets = null,
                    rateLock = RateLockUM.Loading,
                ),
                fees = speiFees.copy(
                    rows = persistentListOf(
                        FeeRowUM(label = stringReference("SPEI $0.50 + 1%"), value = null),
                        FeeRowUM(label = stringReference("Polygon network"), value = "~$0.01"),
                    ),
                    total = null,
                ),
            )
        },
        isSendEnabled = false,
    )

    /** A device clock running ahead cannot time the lock, so the quote shows without a countdown. */
    val summarySpeiUntimed = summarySpeiQuoted.copy(
        transfer = requireNotNull(summarySpeiQuoted.transfer).copy(
            conversion = speiConversion.copy(rateLock = RateLockUM.Hidden),
        ),
    )

    val sending = summary.copy(isSending = true)

    val failedGeneral = TangemPayBankWithdrawPreviewUM.Failed(
        title = resourceReference(R.string.tangempay_withdraw_bank_error_general_title),
        description = resourceReference(R.string.common_try_again_later),
        icon = TangemStatusIcon.Kind.Warning,
        onCloseClick = {},
        onRetryClick = {},
    )

    val failedUnavailable = TangemPayBankWithdrawPreviewUM.Failed(
        title = resourceReference(R.string.tangempay_withdraw_bank_error_recipient_region),
        description = resourceReference(R.string.common_try_again_later),
        icon = TangemStatusIcon.Kind.HeartBroken,
        onCloseClick = {},
        onRetryClick = null,
    )

    val summarySepa = summaryMoneyAccount.copy(
        transfer = requireNotNull(summaryMoneyAccount.transfer).copy(
            amount = transfer.amount.copy(
                from = BankWithdrawFromUM(
                    title = resourceReference(R.string.money_account_eur_main_name),
                    icon = AccountIconUM.Money(MoneyAccountCurrency.EUR),
                ),
                balance = "€1,250.00",
                amount = "€500.00",
            ),
            route = RouteUM(
                rail = BankRail.SEPA,
                title = stringReference("SEPA"),
                eta = stringReference("1–2 business days"),
                fee = "~€1.03",
            ),
            exchangeRate = "1 EURC = 1 EUR",
            fees = FeesUM(
                rows = persistentListOf(
                    FeeRowUM(label = stringReference("Transaction Fee (0%)"), value = "€0"),
                    FeeRowUM(label = stringReference("Banking Fee (SEPA)"), value = "€1"),
                    FeeRowUM(label = stringReference("Network Fee"), value = "~€0.03"),
                ),
                total = "~€1.03",
                poweredBy = PoweredByUM(provider = "MoonPay", onClick = {}),
            ),
            sendingSummary = stringReference("Fees include SEPA service charge and estimated network fee"),
        ),
        recipientCards = persistentListOf(
            RecipientCardUM(
                rows = persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.Iban.label, value = "DE89 3704 0044 0532 0130 00"),
                ),
                onClick = {},
            ),
            RecipientCardUM(
                rows = persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.FirstName.label, value = "Saburo"),
                    DetailRowUM(label = BankWithdrawFormField.LastName.label, value = "Arasaka"),
                    DetailRowUM(label = BankWithdrawFormField.Country.label, value = "Germany"),
                    DetailRowUM(label = BankWithdrawFormField.City.label, value = "Berlin"),
                    DetailRowUM(label = BankWithdrawFormField.AddressLine1.label, value = "Friedrichstraße 43–45"),
                    DetailRowUM(label = BankWithdrawFormField.PostalCode.label, value = "10117"),
                ),
                onClick = {},
            ),
            RecipientCardUM(
                rows = persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.BankName.label, value = "Commerzbank Aktiengesellschaft"),
                ),
                onClick = {},
            ),
        ),
        sendText = stringReference("Send €501.03"),
        deleteOrder = CancelTransferUM(isInProgress = false, onClick = {}),
    )

    /** A resumed order shows its amount and fees at once, while its saved recipient is still loading. */
    val summarySepaRecipientLoading = summarySepa.copy(
        recipientCards = summarySepa.recipientCards.map { card ->
            card.copy(rows = card.rows.map { row -> row.copy(value = null) }.toImmutableList(), onClick = null)
        }.toImmutableList(),
        isSendEnabled = false,
        deleteOrder = null,
    )

    private val transferRows = persistentListOf(
        DetailRowUM(label = resourceReference(R.string.send_recipient), value = "Saburo Arasaka"),
        DetailRowUM(label = BankWithdrawFormField.Iban.label, value = "DE89 … 3000"),
        DetailRowUM(label = resourceReference(R.string.common_sending), value = "€501.03"),
    )

    val recipientCheck = TangemPayBankWithdrawPreviewUM.RecipientCheck(
        rows = transferRows,
        cancelTransfer = CancelTransferUM(isInProgress = false, onClick = {}),
        onCheckLaterClick = {},
    )

    val recipientRejected = TangemPayBankWithdrawPreviewUM.Failed(
        title = resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_title),
        description = resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_description),
        icon = TangemStatusIcon.Kind.Warning,
        onCloseClick = {},
        onRetryClick = {},
        retryText = resourceReference(R.string.alert_button_try_again),
        rows = transferRows,
        cancelTransfer = CancelTransferUM(isInProgress = false, onClick = {}),
    )
}