package com.tangem.features.txhistory.converter

import androidx.annotation.StringRes
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import com.tangem.common.ui.account.AccountIconUM
import com.tangem.common.ui.account.CryptoPortfolioIconConverter
import com.tangem.common.ui.account.toUM
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.common.ui.swap.SwapRateFormatter
import com.tangem.core.res.R
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.components.transactions.state.TxIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.plus
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.styledResourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_swap_horizontal_20
import com.tangem.core.ui.res.generated.icons.ic_card_20
import com.tangem.domain.addressbook.model.portfolioIcon
import com.tangem.domain.express.models.ExchangeTransaction
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.ExpressOnrampStatus
import com.tangem.domain.express.models.ExpressProvider
import com.tangem.domain.express.models.ExpressTransactionAsset
import com.tangem.domain.express.models.OnrampTransaction
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.tokens.model.Amount
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.domain.txhistory.model.OnChainTx
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM.StatusBannerUM.Style
import com.tangem.features.txhistory.model.ResolvedOwner
import com.tangem.features.txhistory.model.TxHistoryLookupContext
import com.tangem.features.txhistory.model.resolveExpressLegOwner
import com.tangem.features.txhistory.model.resolveSwapLegOwners
import com.tangem.utils.StringsSigns
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.time.Duration.Companion.minutes
import com.tangem.core.ui.R as CoreUiR

/**
 * Converts an [ExpressTx] (swap / onramp) to the [TxHistoryDetailsUM.TwoAssets] details card. The `from`/`to` legs come
 * from the express deal ([ExchangeTransaction] asset pair / [OnrampTransaction] fiat→asset), and the network-fee row
 * comes from the matched on-chain leg ([ExpressTx.txInfo]) — but only on a pay-in leg, see [isPayInLeg].
 */
internal class ExpressTxToDetailsUMConverter(
    private val currency: CryptoCurrency,
    private val onGoToProvider: (String) -> Unit,
    private val lookup: TxHistoryLookupContext,
    private val menu: ImmutableList<TxHistoryDetailsUM.MenuItemUM>,
    private val isBalanceHidden: Boolean,
    private val onLearnMoreAboutRefundsClick: () -> Unit = {},
    private val onGoToRefundedTokenClick: (CryptoCurrency) -> Unit = {},
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {

    private val iconStateConverter = CryptoCurrencyToIconStateConverter()
    private val exchangeStatusConverter = ExpressExchangeStatusToUiStatusConverter()
    private val onrampStatusConverter = ExpressOnrampStatusToUiStatusConverter()

    fun convert(value: ExpressTx): TxHistoryDetailsUM.TwoAssets = when (value) {
        is ExpressTx.Swap -> convertExpressSwap(value)
        is ExpressTx.Onramp -> convertExpressOnramp(value)
    }

    /**
     * The two-asset block always renders the deal's `fromAsset`→`toAsset` regardless of [ExpressTx.Swap.isOutgoing] —
     * `isOutgoing` only selects which leg is the *viewed* one in the history row, it does not reorder the detail legs.
     */
    private fun convertExpressSwap(swap: ExpressTx.Swap): TxHistoryDetailsUM.TwoAssets {
        val status = exchangeStatusConverter.convert(swap.tx.status)
        val legOwners = lookup.resolveSwapLegOwners(swap)
        val fromOwner = legOwners.from?.toAssetOwnerUM()
        val toOwner = legOwners.to?.toAssetOwnerUM()
        val refundToken = swap.tx.refundCurrency.takeIf { swap.tx.status == ExpressExchangeStatus.Refunded }
        val isLongRunning = swap.tx.isLongRunning(nowMillis())
        return TxHistoryDetailsUM.TwoAssets(
            header = TxHistoryDetailsUM.HeaderUM(
                icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                status = status,
                title = status.statusAwareTitle(
                    pending = R.string.common_swapping,
                    confirmed = R.string.common_swapped,
                    failed = R.string.transaction_history_status_swap_failed,
                ),
                statusStyle = swap.tx.status.headerStatusStyle(),
                subtitle = headerSubtitle(swap.timestampMillis),
                menu = menu,
            ),
            isBalanceHidden = isBalanceHidden,
            from = swap.tx.fromAsset.toAssetUM(
                label = ownerLabel(fromOwner, fallback = R.string.swapping_from_title_v2, owned = R.string.common_from),
                owner = fromOwner,
                sign = OUTGOING_SIGN,
                // The spent leg always stands as sent — on a failed/refunded deal only the never-received leg fades.
                isFaded = false,
            ),
            to = swap.tx.toAsset.toAssetUM(
                label = ownerLabel(toOwner, fallback = R.string.swapping_to_title, owned = R.string.common_to),
                owner = toOwner,
                sign = status.incomingSign(),
                isFaded = status is Status.Failed,
            ),
            statusBanner = refundToken?.let(::refundedInBanner)
                ?: if (isLongRunning) longTransactionTimeBanner() else swap.tx.status.toStatusBannerUM(),
            rows = swap.toInfoRows(
                currency = currency,
                onProviderClick = swap.providerClick(),
                rateRow = swap.tx.swapRateRow(),
                showProviderType = true,
            ),
            providerButton = refundToken?.let(::goToRefundedTokenButton)
                ?: providerButton(swap.externalTxUrl, swap.tx.status.providerButtonLabel(isLongRunning)),
        )
    }

    /**
     * Refunded terminal with a resolved refund token: the red "Refunded in {symbol}" plaque with the token/network
     * explanation and the underlined "Learn more" link appended to the subtitle.
     */
    private fun refundedInBanner(refundToken: CryptoCurrency) = TxHistoryDetailsUM.StatusBannerUM(
        style = Style.Refunded,
        title = resourceReference(
            id = R.string.express_exchange_notification_refunded_in_title,
            formatArgs = wrappedList(refundToken.symbol),
        ),
        subtitle = resourceReference(
            id = R.string.express_exchange_notification_refunded_in_text,
            formatArgs = wrappedList(refundToken.symbol, refundToken.network.name),
        ) + stringReference(" ") + styledResourceReference(
            id = R.string.common_learn_more,
            spanStyleReference = { SpanStyle(textDecoration = TextDecoration.Underline) },
            onClick = onLearnMoreAboutRefundsClick,
        ),
        isLoading = false,
    )

    /** Bottom "Go to token" CTA of the refunded terminal — opens the refund token's details. */
    private fun goToRefundedTokenButton(refundToken: CryptoCurrency) = TxHistoryDetailsUM.ProviderButtonUM(
        text = resourceReference(R.string.common_go_to_token),
        onClick = { onGoToRefundedTokenClick(refundToken) },
    )

    private fun convertExpressOnramp(onramp: ExpressTx.Onramp): TxHistoryDetailsUM.TwoAssets {
        val status = onrampStatusConverter.convert(onramp.tx.status)
        val toOwner = lookup.resolveExpressLegOwner(
            address = onramp.tx.payoutAddress,
            legCurrency = onramp.tx.toAsset.cryptoCurrency,
        )?.toAssetOwnerUM()
        return TxHistoryDetailsUM.TwoAssets(
            header = TxHistoryDetailsUM.HeaderUM(
                icon = TxIcon.Vector(Icons.ic_card_20),
                status = status,
                title = status.statusAwareTitle(
                    pending = R.string.transaction_history_status_topping_up,
                    confirmed = R.string.tx_history_onramp_topped_up,
                    failed = R.string.transaction_history_status_top_up_failed,
                ),
                statusStyle = onramp.tx.status.headerStatusStyle(),
                subtitle = headerSubtitle(onramp.timestampMillis),
                menu = menu,
            ),
            isBalanceHidden = isBalanceHidden,
            from = onramp.tx.fromFiat.toFiatAssetUM(
                // The fiat side was paid from a card, not a portfolio address — no owner to resolve.
                label = resourceReference(R.string.tx_history_you_paid),
                currencyIcon = onramp.tx.fiatCurrency?.image?.let { imageUrl ->
                    CurrencyIconState.FiatIcon(url = imageUrl, fallbackResId = CoreUiR.drawable.ic_currency_24)
                },
            ),
            to = onramp.tx.toAsset.toAssetUM(
                label = ownerLabel(toOwner, fallback = R.string.swapping_to_title, owned = R.string.common_to),
                owner = toOwner,
                sign = status.incomingSign(),
                isFaded = status is Status.Failed,
            ),
            statusBanner = onramp.tx.status.toStatusBannerUM(),
            rows = onramp.toInfoRows(
                currency = currency,
                onProviderClick = onramp.providerClick(),
                rateRow = onramp.tx.onrampRateRow(),
            ),
            providerButton = providerButton(onramp.externalTxUrl, onramp.tx.status.providerButtonLabel()),
        )
    }

    /**
     * Maps a resolved leg owner to the model shown under the amount: own account / own wallet, the saved contact the
     * address belongs to, or the external address itself.
     */
    private fun ResolvedOwner.toAssetOwnerUM(): TxHistoryDetailsUM.AssetOwnerUM = when (this) {
        is ResolvedOwner.OwnAccount -> TxHistoryDetailsUM.AssetOwnerUM.Account(
            name = account.accountName.toUM().value,
            icon = CryptoPortfolioIconConverter.convert(account.icon),
        )
        is ResolvedOwner.OwnPaymentAccount -> TxHistoryDetailsUM.AssetOwnerUM.PaymentAccount(
            name = account.accountName.toUM().value,
        )
        is ResolvedOwner.OwnMoneyAccount -> TxHistoryDetailsUM.AssetOwnerUM.Account(
            name = account.ownerName,
            icon = AccountIconUM.Money(account.currency),
        )
        is ResolvedOwner.OwnWallet -> TxHistoryDetailsUM.AssetOwnerUM.Wallet(
            name = stringReference(walletInfo.name),
            deviceIconUM = walletInfo.deviceIconUM,
        )
        is ResolvedOwner.SavedContact -> TxHistoryDetailsUM.AssetOwnerUM.Contact(
            name = stringReference(contact.name.value),
            icon = CryptoPortfolioIconConverter.convert(contact.portfolioIcon()),
        )
        is ResolvedOwner.External -> TxHistoryDetailsUM.AssetOwnerUM.Address(rawAddress = address)
    }

    /** Leg caption: the direction-only [fallback] ("You send" / "You receive") without an owner, "From" / "To" with one. */
    private fun ownerLabel(
        owner: TxHistoryDetailsUM.AssetOwnerUM?,
        @StringRes fallback: Int,
        @StringRes owned: Int,
    ): TextReference = resourceReference(if (owner != null) owned else fallback)

    /** Opens the deal's provider page on tap; `null` when the deal has no provider link. */
    private fun ExpressTx.providerClick(): (() -> Unit)? = externalTxUrl?.let { url -> { onGoToProvider(url) } }

    private fun providerButton(url: String?, @StringRes label: Int?): TxHistoryDetailsUM.ProviderButtonUM? {
        if (url == null || label == null) return null
        return TxHistoryDetailsUM.ProviderButtonUM(
            text = resourceReference(label),
            onClick = { onGoToProvider(url) },
        )
    }

    /**
     * Builds one crypto leg of the two-asset block. The ticker symbol and icon come from the resolved
     * [ExpressTransactionAsset.cryptoCurrency]; when it is unresolved the symbol falls back to the network id and the
     * icon slot is left empty ([TxHistoryDetailsUM.AssetUM.currencyIcon] = `null`).
     */
    private fun ExpressTransactionAsset.toAssetUM(
        label: TextReference,
        owner: TxHistoryDetailsUM.AssetOwnerUM?,
        sign: String,
        isFaded: Boolean,
    ): TxHistoryDetailsUM.AssetUM {
        return TxHistoryDetailsUM.AssetUM(
            label = label,
            owner = owner,
            amount = stringReference((sign + formatAmount()).trim()),
            currencyIcon = cryptoCurrency?.let(iconStateConverter::convert),
            isFaded = isFaded,
        )
    }

    /**
     * Builds the fiat ("You paid") leg of an onramp. The paid fiat amount is exact and carries no sign — neither `+`/`−`
     * nor the `~` estimate — so only the value is shown. [currencyIcon] is the paid fiat currency's icon, or `null` when
     * the onramp carries no resolved fiat currency. It never fades: the paid fiat stands as spent even on a failed
     * onramp, where only the never-received crypto leg is struck.
     */
    private fun Amount.toFiatAssetUM(
        label: TextReference,
        currencyIcon: CurrencyIconState?,
    ): TxHistoryDetailsUM.AssetUM {
        return TxHistoryDetailsUM.AssetUM(
            label = label,
            owner = null,
            amount = stringReference(formatFiatAmount()),
            currencyIcon = currencyIcon,
            isFaded = false,
        )
    }
}

// region Status banners

/**
 * Express swap status → the status plaque under the two-asset block.
 *
 * In-flight stages render as [Style.Info] with the rotating loader; [Verifying][ExpressExchangeStatus.Verifying]
 * (KYC) and the paused terminal as [Style.Warning]; the failure terminals as [Style.Error], the refunded terminal as
 * [Style.Refunded] and the [Expired][ExpressExchangeStatus.Expired] one as the red [Style.Expired] clock; the
 * [Finished][ExpressExchangeStatus.Finished] success as [Style.Success] (the plaque then auto-collapses — see
 * `TxHistoryDetailsStatusBanner`). [Unknown][ExpressExchangeStatus.Unknown] carries nothing to show, so it hides the
 * plaque (`null`). The [Refunded][ExpressExchangeStatus.Refunded] mapping here is the fallback for an unresolved
 * refund token — with a resolved one the converter builds the richer "Refunded in {symbol}" plaque.
 */
private fun ExpressExchangeStatus.toStatusBannerUM(): TxHistoryDetailsUM.StatusBannerUM? = when (this) {
    ExpressExchangeStatus.Preview,
    ExpressExchangeStatus.Created,
    ExpressExchangeStatus.ExchangeTxSent,
    ExpressExchangeStatus.Waiting,
    -> loadingBanner(R.string.express_exchange_status_receiving_active)
    ExpressExchangeStatus.WaitingTxHash -> loadingBanner(R.string.express_exchange_status_waiting_tx_hash)
    ExpressExchangeStatus.Confirming -> loadingBanner(R.string.express_exchange_status_confirming_active)
    ExpressExchangeStatus.Exchanging -> loadingBanner(R.string.express_exchange_status_exchanging_active)
    ExpressExchangeStatus.Sending -> loadingBanner(R.string.express_exchange_status_sending_active)
    ExpressExchangeStatus.Verifying -> verificationBanner()
    ExpressExchangeStatus.Refunded -> refundedBanner(R.string.express_exchange_status_refunded)
    ExpressExchangeStatus.Paused -> pausedBanner(R.string.express_exchange_status_paused)
    ExpressExchangeStatus.Failed,
    ExpressExchangeStatus.TxFailed,
    -> failedBanner()
    ExpressExchangeStatus.Expired -> expiredBanner(R.string.tx_history_details_status_expired)
    ExpressExchangeStatus.Finished -> successBanner(R.string.express_exchange_status_exchanged)
    ExpressExchangeStatus.Unknown -> null
}

/**
 * Express onramp status → the status plaque under the two-asset block, mapped per the onramp status spec:
 * the in-flight stages collapse to a blue "In progress" loader — [WaitingForPayment][ExpressOnrampStatus.WaitingForPayment]
 * to "Awaiting funds"; [Verifying][ExpressOnrampStatus.Verifying] (KYC) and [Paused][ExpressOnrampStatus.Paused] are amber;
 * [RefundInProgress][ExpressOnrampStatus.RefundInProgress] is an amber "Refunding" loader;
 * [Failed][ExpressOnrampStatus.Failed] is a red [Style.Error] terminal and [Refunded][ExpressOnrampStatus.Refunded] a
 * red [Style.Refunded] one (with the refund glyph); [Expired][ExpressOnrampStatus.Expired] is a red [Style.Expired]
 * clock terminal; and the [Finished][ExpressOnrampStatus.Finished] success is the only [Style.Success] (auto-collapsed).
 * [Unknown][ExpressOnrampStatus.Unknown] is an unparsed status with nothing to say about the stage, so it hides the
 * plaque (`null`) — same as the swap variant — rather than a loader that would spin forever once polling stops.
 */
private fun ExpressOnrampStatus.toStatusBannerUM(): TxHistoryDetailsUM.StatusBannerUM? = when (this) {
    ExpressOnrampStatus.Created,
    ExpressOnrampStatus.PaymentProcessing,
    ExpressOnrampStatus.Paid,
    ExpressOnrampStatus.Sending,
    -> loadingBanner(R.string.common_in_progress)
    ExpressOnrampStatus.WaitingForPayment -> loadingBanner(R.string.tx_history_onramp_status_awaiting_funds)
    ExpressOnrampStatus.Verifying -> verificationBanner()
    ExpressOnrampStatus.Paused -> pausedBanner(R.string.tx_history_onramp_status_paused)
    ExpressOnrampStatus.RefundInProgress ->
        loadingBanner(R.string.tx_history_onramp_status_refunding, style = Style.Warning)
    ExpressOnrampStatus.Failed -> failedBanner(R.string.tx_history_onramp_status_failed)
    ExpressOnrampStatus.Expired -> expiredBanner(R.string.tx_history_details_status_expired)
    ExpressOnrampStatus.Refunded -> refundedBanner(R.string.tx_history_onramp_status_refunded)
    ExpressOnrampStatus.Finished -> successBanner(R.string.express_exchange_status_bought)
    ExpressOnrampStatus.Unknown -> null
}

/**
 * Label of the bottom CTA for an express swap, or `null` for statuses that need no provider action. The KYC
 * [Verifying][ExpressExchangeStatus.Verifying] state sends the user to verification; the failure terminals and the
 * [Paused][ExpressExchangeStatus.Paused] hold send them to the provider (to track / resume / refund). Mirrors the
 * failed/verification/paused banners (the existing express block uses the same per-tx link for all of them). A deal
 * stuck past the long-running threshold overrides all of them with "Go to provider" — see [isLongRunning].
 */
@StringRes
private fun ExpressExchangeStatus.providerButtonLabel(isLongRunning: Boolean): Int? {
    if (isLongRunning) return R.string.common_go_to_provider
    return when (this) {
        ExpressExchangeStatus.Verifying -> R.string.common_go_to_verification
        ExpressExchangeStatus.Paused,
        ExpressExchangeStatus.Failed,
        ExpressExchangeStatus.TxFailed,
        ExpressExchangeStatus.Expired,
        -> R.string.common_go_to_provider
        else -> null
    }
}

/**
 * A deal paused by the provider buckets as in flight, so the header would read as ordinary blue progress. It needs the
 * user to act, so the header alerts in amber instead — matching its [pausedBanner]. Every other status keeps its
 * bucket's own colors.
 */
private fun ExpressExchangeStatus.headerStatusStyle(): TxHistoryDetailsUM.HeaderUM.StatusStyle =
    if (this == ExpressExchangeStatus.Paused) {
        TxHistoryDetailsUM.HeaderUM.StatusStyle.Warning
    } else {
        TxHistoryDetailsUM.HeaderUM.StatusStyle.Default
    }

/** Onramp counterpart of the swap [headerStatusStyle] — see it for why paused is singled out. */
private fun ExpressOnrampStatus.headerStatusStyle(): TxHistoryDetailsUM.HeaderUM.StatusStyle =
    if (this == ExpressOnrampStatus.Paused) {
        TxHistoryDetailsUM.HeaderUM.StatusStyle.Warning
    } else {
        TxHistoryDetailsUM.HeaderUM.StatusStyle.Default
    }

/** Label of the bottom CTA for an express onramp, or `null` for statuses that need no provider action. */
@StringRes
private fun ExpressOnrampStatus.providerButtonLabel(): Int? = when (this) {
    ExpressOnrampStatus.Verifying -> R.string.common_go_to_verification
    ExpressOnrampStatus.Paused,
    ExpressOnrampStatus.Failed,
    ExpressOnrampStatus.Expired,
    ExpressOnrampStatus.Refunded,
    -> R.string.common_go_to_provider
    else -> null
}

/** In-progress plaque with the rotating loader; [style] is [Info] (blue) by default, [Warning] for a running refund. */
private fun loadingBanner(@StringRes title: Int, style: Style = Style.Info) = TxHistoryDetailsUM.StatusBannerUM(
    style = style,
    title = resourceReference(title),
    isLoading = true,
)

private fun successBanner(@StringRes title: Int) = TxHistoryDetailsUM.StatusBannerUM(
    style = Style.Success,
    title = resourceReference(title),
    isLoading = false,
)

private fun pausedBanner(@StringRes title: Int) = TxHistoryDetailsUM.StatusBannerUM(
    style = Style.Warning,
    title = resourceReference(title),
    subtitle = resourceReference(R.string.tx_history_transaction_paused_notification_title),
    isLoading = false,
)

/** Refunded (red) terminal with the refund-arrow glyph. */
private fun refundedBanner(@StringRes title: Int) = TxHistoryDetailsUM.StatusBannerUM(
    style = Style.Refunded,
    title = resourceReference(title),
    isLoading = false,
)

/** Expired (red) terminal with the clock glyph. */
private fun expiredBanner(@StringRes title: Int) = TxHistoryDetailsUM.StatusBannerUM(
    style = Style.Expired,
    title = resourceReference(title),
    isLoading = false,
)

/** Failure terminal: red plaque with the shared "visit provider to refund" hint. */
private fun failedBanner(@StringRes title: Int = R.string.express_exchange_status_failed) =
    TxHistoryDetailsUM.StatusBannerUM(
        style = Style.Error,
        title = resourceReference(title),
        subtitle = resourceReference(R.string.express_exchange_notification_failed_text),
        isLoading = false,
    )

private val LONG_RUNNING_THRESHOLD = 15.minutes

/**

 * stages that wait on the user's own pay-in ([Waiting][ExpressExchangeStatus.Waiting] /
 * [WaitingTxHash][ExpressExchangeStatus.WaitingTxHash] / [ExchangeTxSent][ExpressExchangeStatus.ExchangeTxSent]) count
 * as stuck only once that pay-in is on chain — before that the deal waits on the user, not on the provider.
 */
private fun ExchangeTransaction.isLongRunning(nowMillis: Long): Boolean {
    if (nowMillis - createdAtMillis <= LONG_RUNNING_THRESHOLD.inWholeMilliseconds) return false
    return when (status) {
        ExpressExchangeStatus.Confirming,
        ExpressExchangeStatus.Exchanging,
        ExpressExchangeStatus.Sending,
        -> true
        ExpressExchangeStatus.Waiting,
        ExpressExchangeStatus.WaitingTxHash,
        ExpressExchangeStatus.ExchangeTxSent,
        -> payinHash != null
        ExpressExchangeStatus.Preview,
        ExpressExchangeStatus.Created,
        ExpressExchangeStatus.Verifying,
        ExpressExchangeStatus.Paused,
        ExpressExchangeStatus.Finished,
        ExpressExchangeStatus.Failed,
        ExpressExchangeStatus.TxFailed,
        ExpressExchangeStatus.Refunded,
        ExpressExchangeStatus.Expired,
        ExpressExchangeStatus.Unknown,
        -> false
    }
}

/** Amber plaque of a stuck deal — replaces the stage banner the status alone would render. */
private fun longTransactionTimeBanner() = TxHistoryDetailsUM.StatusBannerUM(
    style = Style.Warning,
    title = resourceReference(R.string.express_exchange_notification_long_transaction_time_title),
    subtitle = resourceReference(R.string.express_exchange_notification_long_transaction_time_text),
    isLoading = false,
)

/** KYC verification: amber plaque with the "visit provider for verification" hint. */
private fun verificationBanner() = TxHistoryDetailsUM.StatusBannerUM(
    style = Style.Warning,
    title = resourceReference(R.string.express_exchange_status_verifying),
    subtitle = resourceReference(R.string.express_exchange_notification_verification_text),
    isLoading = false,
)

// endregion

// region Info rows (provider / rate / network fee)

/**
 * Detail rows of an express op, in order: the [provider] row (its name), the effective-[rateRow] row, then the
 * network-fee row from the matched on-chain leg. Each is dropped when its data is absent — the provider while it is
 * unresolved, the rate while an amount is missing / non-positive (see [swapRateRow] / [onrampRateRow]), the fee while
 * no on-chain leg / fee is present or the viewed leg is not a pay-in one (see [isPayInLeg]).
 */
private fun ExpressTx.toInfoRows(
    currency: CryptoCurrency,
    onProviderClick: (() -> Unit)?,
    rateRow: TxHistoryDetailsUM.InfoRowUM?,
    showProviderType: Boolean = false,
): ImmutableList<TxHistoryDetailsUM.InfoRowUM> = buildList {
    provider?.let { add(it.providerRow(onProviderClick, showType = showProviderType)) }
    rateRow?.let { add(it) }
    if (isPayInLeg) addAll(txInfo.feeRows(currency))
}.toImmutableList()

private fun ExpressProvider.providerRow(onClick: (() -> Unit)?, showType: Boolean): TxHistoryDetailsUM.InfoRowUM =
    TxHistoryDetailsUM.InfoRowUM(
        label = resourceReference(R.string.express_provider),
        value = stringReference(if (showType) "$name ${StringsSigns.DOT} ${type.typeName}" else name),
        // The arrow link affordance is shown only when the row opens the provider page.
        trailingIconRes = onClick?.let { CoreUiR.drawable.ic_arrow_top_right_24 },
        onClick = onClick,
    )

/** Detail rows pulled from the matched on-chain leg of an express op; empty while the leg has not loaded. */
private fun OnChainTx?.feeRows(currency: CryptoCurrency): ImmutableList<TxHistoryDetailsUM.InfoRowUM> =
    (this as? OnChainTx.BSDK)?.txInfo?.feeRows(currency) ?: persistentListOf()

// endregion

// region Rate row

private const val RATE_MAX_DECIMALS = 8

/**
 * Effective swap rate row `1 {base} ≈ {x} {quote}`. The base/quote direction and formatting follow the app-wide
 * [SwapRateFormatter] rules ([REDACTED_TASK_KEY]) so the pair reads the same as on the swap screen. Hidden (`null`) when a leg
 * has no resolved [CryptoCurrency] (the direction rules need the currency type — no way to pick a canonical base) or
 * when an amount is missing or non-positive.
 */
private fun ExchangeTransaction.swapRateRow(): TxHistoryDetailsUM.InfoRowUM? {
    val fromCurrency = fromAsset.cryptoCurrency ?: return null
    val toCurrency = toAsset.cryptoCurrency ?: return null
    val fromAmount = fromAsset.amount.takeIfPositive() ?: return null
    val toAmount = toAsset.amount.takeIfPositive() ?: return null

    val value = SwapRateFormatter.formatRate(
        from = fromCurrency,
        to = toCurrency,
        fromAmount = fromAmount,
        toAmount = toAmount,
    )
    return rateRowUM(value)
}

/**
 * Effective onramp rate row `1 {crypto} ≈ {x} {fiat}`, computed on the fly as `x = fiatPaid / cryptoReceived`. The API's
 * nominal `rate` / `rate_usd` are intentionally ignored to avoid UI drift from hidden fees. Hidden (`null`) when an
 * amount is missing or non-positive.
 */
private fun OnrampTransaction.onrampRateRow(): TxHistoryDetailsUM.InfoRowUM? {
    val fiatPaid = fromFiat.value.takeIfPositive() ?: return null
    val cryptoReceived = toAsset.amount.takeIfPositive() ?: return null
    // Divide at full precision; the fiat formatter then rounds the rate to the currency's display scale.
    val rate = fiatPaid.divide(cryptoReceived, RATE_MAX_DECIMALS, RoundingMode.HALF_UP)
    val cryptoSymbol = toAsset.displaySymbol
    val fiatCode = fromFiat.fiatCode
    val value = rateText(
        base = oneOf(cryptoSymbol),
        quote = rate.format {
            fiat(fiatCurrencyCode = fiatCode, fiatCurrencySymbol = fromFiat.currencySymbol, ignoreSymbolPosition = true)
        },
    )
    return rateRowUM(value)
}

private fun rateRowUM(value: String): TxHistoryDetailsUM.InfoRowUM = TxHistoryDetailsUM.InfoRowUM(
    label = resourceReference(R.string.common_rate),
    value = stringReference(value),
)

/**
 * Leading `1 {symbol}` of the rate, e.g. `1 POL` — number-first, matching the amount legs (the crypto formatter forces a
 * two-decimal minimum, so the literal `1` is built directly rather than via [crypto]).
 */
private fun oneOf(symbol: String): String = "1${StringsSigns.NON_BREAKING_SPACE}$symbol"

private fun rateText(base: String, quote: String): String {
    return "${base.trim()} ${StringsSigns.APPROXIMATE} ${quote.trim()}"
}

private fun BigDecimal?.takeIfPositive(): BigDecimal? = this?.takeIf { it > BigDecimal.ZERO }

// endregion

// region Amount signs

/** Leading sign of the pay-in / "You send" leg: always `−` — the funds left regardless of how the deal ended. */
private const val OUTGOING_SIGN = "${StringsSigns.MINUS_SIGN}${StringsSigns.THIN_SPACE}"

/**
 * Leading sign of the payout / "You receive" leg: `~` while in flight (the final received amount is still an estimate),
 * `+` once the funds have settled, and dropped on a failed deal (the amount is then only struck through).
 */
private fun Status.incomingSign(): String = when (this) {
    is Status.Unconfirmed -> "${StringsSigns.TILDE_SIGN}${StringsSigns.THIN_SPACE}"
    is Status.Confirmed, is Status.PendingSignature -> "${StringsSigns.PLUS}${StringsSigns.THIN_SPACE}"
    is Status.Failed -> ""
}

// endregion