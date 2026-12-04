package com.tangem.features.tangempay.withdraw.bank.preview.state

import androidx.annotation.StringRes
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.default
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.simple
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.amount.state.feeText
import com.tangem.features.tangempay.withdraw.bank.amount.state.formatFiat
import com.tangem.features.tangempay.withdraw.bank.amount.state.toEtaReference
import com.tangem.features.tangempay.withdraw.bank.amount.state.toTitleReference
import com.tangem.features.tangempay.withdraw.bank.model.charge
import com.tangem.features.tangempay.withdraw.bank.model.isNetworkFeeCharged
import com.tangem.features.tangempay.withdraw.bank.amount.state.totalFeeText
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormFields
import com.tangem.features.tangempay.withdraw.bank.form.model.IbanFormat
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawCharge
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawFromFactory
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawHeaderFactory
import com.tangem.features.tangempay.withdraw.bank.model.isRailLocked
import com.tangem.features.tangempay.withdraw.bank.model.recipientDetails
import com.tangem.features.tangempay.withdraw.bank.model.toFormValues
import com.tangem.features.tangempay.withdraw.bank.navigation.BankWithdrawEditTarget
import com.tangem.features.tangempay.withdraw.bank.navigation.TangemPayBankWithdrawInnerRoute
import com.tangem.features.tangempay.withdraw.bank.preview.model.LockedQuote
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewFailure
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewState
import com.tangem.features.tangempay.withdraw.bank.preview.model.toOrderRequest
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.AmountCardUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.CancelTransferUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.ConversionUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.DetailRowUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.FeeRowUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.FeesUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RateLockUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RecipientCardUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RouteUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.TransferUM
import com.tangem.features.tangempay.withdraw.toFullName
import com.tangem.utils.StringsSigns.TILDE_SIGN
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.util.Currency
import java.util.Locale

private const val RATE_DECIMALS = 2
private const val SECONDS_PER_MINUTE = 60

private val ACCOUNT_FIELDS = setOf(
    BankWithdrawFormField.AccountNumber,
    BankWithdrawFormField.RoutingNumber,
    BankWithdrawFormField.Clabe,
    BankWithdrawFormField.Iban,
    BankWithdrawFormField.BankName,
)

internal class TangemPayBankWithdrawPreviewUMFactory(
    sourceAccount: BankWithdrawSourceAccount,
    private val callbacks: Callbacks,
) {

    private val iconConverter = CryptoCurrencyToIconStateConverter(shouldGrayscaleTestnet = false)

    private val from = BankWithdrawFromFactory.create(sourceAccount)

    private val isNetworkFeeCharged = sourceAccount.isNetworkFeeCharged

    private val isEurAccount = sourceAccount.isEurAccount

    fun create(draft: BankWithdrawDraft, state: PreviewState): TangemPayBankWithdrawPreviewUM {
        val charge = draft.charge(quote = state.quote?.quote)
        val failure = state.failure
        if (failure != null) return createFailed(failure = failure, draft = draft, charge = charge)
        if (state.isRecipientCheckShown(draft)) {
            return TangemPayBankWithdrawPreviewUM.RecipientCheck(
                rows = createTransferRows(draft = draft, charge = charge),
                cancelTransfer = createCancelTransfer(state),
                onCheckLaterClick = callbacks.onCheckLaterClick,
            )
        }
        return TangemPayBankWithdrawPreviewUM.Summary(
            header = BankWithdrawHeaderFactory.create(
                draft = draft,
                step = TangemPayBankWithdrawInnerRoute.Preview,
                onCloseClick = callbacks.onCloseClick,
            ),
            transfer = createTransfer(draft = draft, state = state, charge = charge),
            recipientCards = draft.recipientDetails()?.let { details ->
                createRecipientCards(
                    details = details,
                    values = draft.shownRecipientValues(details = details, countryNames = state.countryNames),
                    isEditable = draft.recipient == null && !state.isSending,
                )
            } ?: persistentListOf(),
            isSending = state.isSending || state.isCheckingRecipient,
            isSendEnabled = draft.toOrderRequest() != null &&
                !state.isCheckingRecipient &&
                !state.isCancellingTransfer &&
                (!draft.isConverting() || draft.isQuotedWithinBalance(charge)),
            sendText = createSendText(draft = draft, charge = charge),
            isColdWallet = state.isColdWallet,
            onBackClick = callbacks.onBackClick,
            onCloseClick = callbacks.onCloseClick,
            onSendClick = callbacks.onSendClick,
            cancelTransfer = createCancelTransfer(state).takeIf { isEurAccount },
        )
    }

    private fun PreviewState.isRecipientCheckShown(draft: BankWithdrawDraft): Boolean =
        isRecipientCheckOutlasting || isCheckingRecipient && draft.recipient == null

    private fun createCancelTransfer(state: PreviewState) = CancelTransferUM(
        isInProgress = state.isCancellingTransfer,
        onClick = callbacks.onCancelTransferClick,
    )

    private fun createTransferRows(draft: BankWithdrawDraft, charge: BankWithdrawCharge?): ImmutableList<DetailRowUM> {
        val details = draft.recipientDetails()
        return listOfNotNull(
            details?.beneficiary?.toFullName()?.toDetailRow(resourceReference(R.string.send_recipient)),
            details?.accountNumber?.let(IbanFormat::mask)?.toDetailRow(BankWithdrawFormField.Iban.label),
            draft.totalText(charge)?.toDetailRow(resourceReference(R.string.common_sending)),
        ).toImmutableList()
    }

    private fun String.toDetailRow(label: TextReference): DetailRowUM? =
        trim().takeIf(String::isNotEmpty)?.let { value -> DetailRowUM(label = label, value = value) }

    private fun createTransfer(
        draft: BankWithdrawDraft,
        state: PreviewState,
        charge: BankWithdrawCharge?,
    ): TransferUM? {
        val amount = draft.amount ?: return null
        val source = draft.source ?: return null
        val destination = draft.destination ?: return null
        val total = draft.totalText(charge) ?: return null
        val currency = Currency.getInstance(destination.fee.currency)
        val railTitle = destination.toTitleReference()
        val fee = destination.totalFeeText(draft.networkFee)
        val isSending = state.isSending
        val isConverting = draft.isConverting()
        val quoted = (charge as? BankWithdrawCharge.Quoted)?.takeIf { isConverting }
        val fees = if (isNetworkFeeCharged) {
            createFees(
                destination = destination,
                charge = if (isConverting) quoted else charge,
                networkFee = draft.networkFee,
                networkName = source.network.name,
                railTitle = railTitle,
            )
        } else {
            null
        }
        return TransferUM(
            amount = AmountCardUM(
                from = from,
                balance = source.fiatBalance.formatFiat(currency).orMaskWithStars(state.isBalanceHidden),
                amount = amount.formatFiat(currency),
                icon = iconConverter.convert(source.token),
                symbol = source.token.symbol,
                onClick = if (isSending) {
                    null
                } else {
                    { callbacks.onEditClick(BankWithdrawEditTarget.Amount) }
                },
            ),
            route = RouteUM(
                rail = destination.rail,
                title = railTitle,
                eta = destination.toEtaReference(),
                fee = if (fees != null) {
                    fees.total
                } else {
                    destination.feeText(amount = amount, networkFee = draft.networkFee)
                },
                onClick = if (isSending || draft.isRailLocked) null else callbacks.onRailClick,
            ),
            conversion = if (isConverting) {
                createConversion(destination = destination, lockedQuote = state.quote)
            } else {
                null
            },
            fees = fees,
            sendingSummary = if (isNetworkFeeCharged) {
                resourceReference(R.string.money_account_send_fees_footer, wrappedList(railTitle))
            } else {
                resourceReference(
                    R.string.tangempay_withdraw_bank_sending_summary,
                    wrappedList(total, railTitle, fee),
                )
            },
        )
    }

    private fun createConversion(destination: OfframpDestination, lockedQuote: LockedQuote?): ConversionUM {
        val currency = Currency.getInstance(destination.fee.currency)
        val quote = lockedQuote?.quote
        return ConversionUM(
            rate = quote?.let { terms ->
                val rate = terms.exchangeRate.format { simple(decimals = RATE_DECIMALS).default() }
                "1 ${currency.currencyCode} = $rate ${terms.destinationCurrency}"
            },
            recipientGets = quote?.let { it.destinationAmount.formatIn(it.destinationCurrency) },
            rateLock = lockedQuote.toRateLock(),
        )
    }

    private fun createFees(
        destination: OfframpDestination,
        charge: BankWithdrawCharge?,
        networkFee: BigDecimal,
        networkName: String,
        railTitle: TextReference,
    ): FeesUM {
        val currency = Currency.getInstance(destination.fee.currency)
        return FeesUM(
            rows = persistentListOf(
                FeeRowUM(
                    label = destination.railFeeLabel(railTitle),
                    value = charge?.let { it.railFee.formatFiat(currency).approximateUnless(it.isRailFeeExact) },
                ),
                FeeRowUM(
                    label = resourceReference(R.string.money_account_send_fees_network, wrappedList(networkName)),
                    value = networkFee.formatFiat(currency).approximateUnless(isExact = false),
                ),
            ),
            total = charge?.feesTotalText(networkFee = networkFee, currency = currency),
        )
    }

    private fun OfframpDestination.railFeeLabel(railTitle: TextReference): TextReference = if (rail == BankRail.SPEI) {
        combinedReference(railTitle, stringReference(" ${totalFeeText(networkFee = BigDecimal.ZERO)}"))
    } else {
        railTitle
    }

    private fun LockedQuote?.toRateLock(): RateLockUM = when {
        this == null -> RateLockUM.Loading
        secondsLeft == null -> RateLockUM.Hidden
        else -> RateLockUM.Countdown(
            text = resourceReference(
                id = R.string.money_account_send_rate_lock,
                formatArgs = wrappedList(secondsLeft.toMinutesAndSeconds()),
            ),
        )
    }

    private fun createSendText(draft: BankWithdrawDraft, charge: BankWithdrawCharge?): TextReference {
        val total = draft.totalText(charge)
        return when {
            !isNetworkFeeCharged || total == null -> resourceReference(R.string.common_send)
            else -> resourceReference(R.string.money_account_send_send_button, wrappedList(total))
        }
    }

    private fun BankWithdrawDraft.isConverting(): Boolean = isNetworkFeeCharged && destination?.rail == BankRail.SPEI

    private fun BankWithdrawDraft.isQuotedWithinBalance(charge: BankWithdrawCharge?): Boolean {
        val balance = source?.fiatBalance ?: return false
        return charge is BankWithdrawCharge.Quoted && charge.total(networkFee) <= balance
    }

    private fun BankWithdrawDraft.totalText(charge: BankWithdrawCharge?): String? {
        val destination = destination ?: return null
        return charge?.total(networkFee)?.formatFiat(Currency.getInstance(destination.fee.currency))
    }

    private fun createRecipientCards(
        details: BankAccountDetails,
        values: Map<BankWithdrawFormField, String?>,
        isEditable: Boolean,
    ): ImmutableList<RecipientCardUM> {
        val recipientFields = BankWithdrawFormFields.recipientDetails(
            isBusiness = details.beneficiary is Beneficiary.Business,
            rail = details.rail,
        )
        // A CLABE already names the bank, so a SPEI recipient gets no bank card even if the backend keeps a bank name.
        val bankCard = when (details.rail) {
            BankRail.ACH,
            BankRail.WIRE,
            null,
            -> BankWithdrawFormFields.bankDetails to BankWithdrawEditTarget.BankDetails
            BankRail.SPEI, BankRail.SEPA -> null
        }
        val cards = listOfNotNull(
            recipientFields.filter { it in ACCOUNT_FIELDS } to BankWithdrawEditTarget.RecipientDetails,
            recipientFields.filterNot { it in ACCOUNT_FIELDS } to BankWithdrawEditTarget.RecipientDetails,
            bankCard,
        )
        return cards.mapNotNull { (fields, target) ->
            val rows = fields.mapNotNull { field ->
                if (field !in values) return@mapNotNull null
                val value = values[field]
                // A saved recipient can come back missing a value, and an empty row reads as missing data.
                if (value?.isBlank() == true) {
                    null
                } else {
                    DetailRowUM(label = field.label, value = value?.let(field::displayed))
                }
            }
            // A saved recipient can miss every value of a card, and a rowless card only adds a gap to the screen.
            if (rows.isEmpty()) return@mapNotNull null
            RecipientCardUM(
                rows = rows.toImmutableList(),
                onClick = if (isEditable) {
                    { callbacks.onEditClick(target) }
                } else {
                    null
                },
            )
        }.toImmutableList()
    }

    /**
     * A recipient added here shows the names picked in the form; a saved one comes back with codes instead. A null
     * value is one still loading.
     */
    private fun BankWithdrawDraft.shownRecipientValues(
        details: BankAccountDetails,
        countryNames: Map<String, String>?,
    ): Map<BankWithdrawFormField, String?> {
        val values = details.toFormValues()
        if (recipient == null) return values + newRecipient.displayNames.filterValues(String::isNotBlank)
        return savedRecipientValues(values = values, rail = details.rail, countryNames = countryNames)
    }

    /**
     * The country is named from the country picker's list: unknown while the list loads, and the code when the list
     * has no name for it. A SEPA holder's region outside the US is left out: it is typed in by hand, and the backend
     * keeps a short code of its own for it ("Berlin" -> "BE", Ile-de-France -> "J") that no list names reliably, so
     * the code would read as the region's name.
     */
    private fun savedRecipientValues(
        values: Map<BankWithdrawFormField, String>,
        rail: BankRail?,
        countryNames: Map<String, String>?,
    ): Map<BankWithdrawFormField, String?> {
        val countryCode = values[BankWithdrawFormField.Country]
        val isRegionCodeUnnamed = rail == BankRail.SEPA && !BankWithdrawFormFields.isUsRecipientCountry(values)
        return buildMap {
            putAll(values)
            if (countryCode != null) {
                val countryName = countryNames?.let { names -> names[countryCode.uppercase()] ?: countryCode }
                put(BankWithdrawFormField.Country, countryName)
            }
            if (isRegionCodeUnnamed) remove(BankWithdrawFormField.Region)
        }
    }

    private fun createFailed(
        failure: PreviewFailure,
        draft: BankWithdrawDraft,
        charge: BankWithdrawCharge?,
    ): TangemPayBankWithdrawPreviewUM.Failed = when (failure) {
        PreviewFailure.RecipientRegion -> unavailable(R.string.tangempay_withdraw_bank_error_recipient_region)
        PreviewFailure.SenderRegion -> unavailable(R.string.tangempay_withdraw_bank_error_sender_region)
        PreviewFailure.Business -> unavailable(R.string.tangempay_withdraw_bank_error_business)
        PreviewFailure.UnsupportedConfiguration -> unavailable(R.string.tangempay_withdraw_bank_error_region_title)
        PreviewFailure.General -> general(onRetryClick = callbacks.onRetryClick)
        PreviewFailure.TransferOutcomeUnknown -> general(onRetryClick = null)
        PreviewFailure.RecipientRejected -> TangemPayBankWithdrawPreviewUM.Failed(
            title = resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_title),
            description = resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_description),
            icon = TangemStatusIcon.Kind.Warning,
            onCloseClick = callbacks.onCloseClick,
            onRetryClick = null,
            rows = createTransferRows(draft = draft, charge = charge),
        )
    }

    private fun general(onRetryClick: (() -> Unit)?) = TangemPayBankWithdrawPreviewUM.Failed(
        title = resourceReference(R.string.tangempay_withdraw_bank_error_general_title),
        description = resourceReference(R.string.common_try_again_later),
        icon = TangemStatusIcon.Kind.Warning,
        onCloseClick = callbacks.onCloseClick,
        onRetryClick = onRetryClick,
    )

    private fun unavailable(@StringRes titleRes: Int) = TangemPayBankWithdrawPreviewUM.Failed(
        title = resourceReference(titleRes),
        description = resourceReference(R.string.common_try_again_later),
        icon = TangemStatusIcon.Kind.HeartBroken,
        onCloseClick = callbacks.onCloseClick,
        onRetryClick = null,
    )

    data class Callbacks(
        val onBackClick: () -> Unit,
        val onCloseClick: () -> Unit,
        val onSendClick: () -> Unit,
        val onRetryClick: () -> Unit,
        val onEditClick: (BankWithdrawEditTarget) -> Unit,
        val onRailClick: () -> Unit,
        val onCheckLaterClick: () -> Unit,
        val onCancelTransferClick: () -> Unit,
    )
}

private fun BankWithdrawCharge.feesTotalText(networkFee: BigDecimal, currency: Currency): String =
    totalFee(networkFee).formatFiat(currency).approximateUnless(isRailFeeExact)

private val BankWithdrawCharge.isRailFeeExact: Boolean
    get() = when (this) {
        is BankWithdrawCharge.Scheduled -> true
        is BankWithdrawCharge.Quoted -> isRailFeeQuoted
    }

private fun String.approximateUnless(isExact: Boolean): String = if (isExact) this else TILDE_SIGN + this

private fun BankWithdrawFormField.displayed(value: String): String =
    if (this == BankWithdrawFormField.Iban) IbanFormat.mask(value) else value

private fun BigDecimal.formatIn(currencyCode: String): String =
    runCatching { Currency.getInstance(currencyCode) }.getOrNull()?.let { formatFiat(it) }
        ?: "${format { simple(decimals = RATE_DECIMALS).default() }} $currencyCode"

private fun Long.toMinutesAndSeconds(): String =
    String.format(Locale.ROOT, "%02d:%02d", this / SECONDS_PER_MINUTE, this % SECONDS_PER_MINUTE)