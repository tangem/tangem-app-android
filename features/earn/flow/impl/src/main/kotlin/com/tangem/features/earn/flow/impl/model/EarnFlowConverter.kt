package com.tangem.features.earn.flow.impl.model

import androidx.annotation.DrawableRes
import com.tangem.common.ui.account.AccountTitleUM
import com.tangem.common.ui.amountScreen.AmountScreenClickIntents
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.common.ui.amountScreen.utils.getFiatReference
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.buttons.predefined.PredefinedPercentButtonUM
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.statusscreen.TangemStatusScreen
import com.tangem.core.ui.extensions.ImageReference
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.anyDecimals
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.api.ui.EarnRowUM
import com.tangem.features.earn.flow.api.EarnFlowProduct
import com.tangem.features.earn.flow.impl.ui.state.EarnAmountUM
import com.tangem.features.earn.flow.impl.ui.state.EarnConfirmUM
import com.tangem.features.earn.flow.impl.ui.state.EarnIconsUM
import com.tangem.features.earn.flow.impl.ui.state.EarnLegalLinkUM
import com.tangem.features.earn.flow.impl.ui.state.EarnLegalUM
import com.tangem.features.earn.flow.impl.ui.state.EarnResultUM
import com.tangem.features.earn.product.api.product.EarnHowItWorks
import com.tangem.features.earn.product.api.product.EarnLegal
import com.tangem.features.earn.product.api.product.EarnProvider
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.product.toUM
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.EarnActionInput
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.product.api.session.EarnFlowExit
import com.tangem.features.earn.product.api.session.EarnPlan
import com.tangem.features.earn.product.api.session.EarnResult
import com.tangem.features.earn.product.api.session.EarnResultButton
import com.tangem.features.earn.product.api.session.EarnStatusDetail
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.utils.StringsSigns
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import javax.inject.Inject

internal class EarnFlowConverter @Inject constructor() {

    private val iconStateConverter = CryptoCurrencyToIconStateConverter()

    /** `null` for an action without an amount: its flow opens on the confirmation. */
    fun amount(state: EarnFlowState, screens: EarnFlowScreens): EarnAmountUM? {
        if (screens.action.input !is EarnActionInput.Amount) return null
        return amount(
            action = screens.action,
            product = screens.productOf(state),
            amountState = state.amountState,
            balance = state.maxAmount,
            status = state.status,
            isFeeReady = state.feeSelection != null,
            isPreparing = state.isPreparing,
            notifications = EarnFlowNotifications.amount(
                state = state,
                isFromPosition = screens.action.isFromPosition,
                onFeeReload = screens.onFeeReload,
            ),
            clickIntents = screens.clickIntents,
            callbacks = screens.amountCallbacks,
            source = state.source,
            howItWorks = state.howItWorks,
            isBalanceHidden = state.isBalanceHidden,
        )
    }

    fun confirm(state: EarnFlowState, screens: EarnFlowScreens): EarnConfirmUM? {
        val status = state.status ?: return null
        return confirm(
            action = screens.action,
            product = screens.productOf(state),
            plan = state.plan ?: state.sentPlan,
            status = status,
            appCurrency = state.appCurrency,
            signing = state.signing,
            isFeeReady = state.feeSelection != null,
            isAmountValid = !state.isAmountInvalid,
            isPreparing = state.isPreparing,
            notifications = EarnFlowNotifications.confirm(
                state = state,
                isFromPosition = screens.action.isFromPosition,
                onFeeReload = screens.onFeeReload,
            ),
            walletIcon = state.walletIcon,
            isHoldToConfirm = state.isHoldToConfirm,
            callbacks = screens.confirmCallbacks,
        )
    }

    fun result(state: EarnFlowState, screens: EarnFlowScreens): EarnResultUM? {
        val result = state.result ?: return null
        val txStatus = state.txStatus ?: return null
        val status = state.status ?: return null
        return result(
            result = result,
            txStatus = txStatus,
            status = status,
            explorerUrl = state.explorerUrl,
            subtitle = result.subtitle ?: amountAndDate(state),
            provider = screens.product.provider,
            callbacks = screens.resultCallbacks,
        )
    }

    @Suppress("LongParameterList")
    fun amount(
        action: EarnFlowAction,
        product: EarnFlowProduct,
        amountState: AmountState,
        balance: BigDecimal?,
        status: CryptoCurrencyStatus?,
        isFeeReady: Boolean,
        isPreparing: Boolean,
        notifications: ImmutableList<NotificationUM>,
        clickIntents: AmountScreenClickIntents,
        callbacks: EarnAmountCallbacks,
        source: AccountTitleUM? = null,
        howItWorks: EarnHowItWorks? = product.howItWorks,
        isBalanceHidden: Boolean = false,
    ): EarnAmountUM = EarnAmountUM(
        title = action.title(product.title),
        amountState = amountState.forEarnCard(
            balance = balance,
            status = status,
            source = source,
            isBalanceHidden = isBalanceHidden,
            position = product.takeIf { action.isFromPosition },
        ),
        clickIntents = clickIntents,
        percents = percents(callbacks),
        notice = action.notice,
        notifications = notifications,
        primary = TangemButtonUM(
            text = action.label,
            variant = TangemButton.Variant.Primary,
            size = TangemButton.Size.X12,
            isEnabled = isFeeReady &&
                !isPreparing &&
                (amountState as? AmountState.Data)?.isPrimaryButtonEnabled == true &&
                notifications.none { it is NotificationUM.Error },
            isLoading = isPreparing,
            onClick = callbacks.onSubmit,
        ),
        onHowItWorksClick = callbacks.onHowItWorksClick.takeIf { howItWorks != null },
        isFromPosition = action.isFromPosition,
    )

    /** [plan] is `null` until the first `prepare` succeeds: the screen still shows the fee block and its cards. */
    @Suppress("LongParameterList")
    fun confirm(
        action: EarnFlowAction,
        product: EarnFlowProduct,
        plan: EarnPlan?,
        status: CryptoCurrencyStatus,
        appCurrency: AppCurrency?,
        signing: EarnSigningState,
        isFeeReady: Boolean,
        isAmountValid: Boolean,
        isPreparing: Boolean,
        notifications: ImmutableList<NotificationUM>,
        @DrawableRes walletIcon: Int?,
        isHoldToConfirm: Boolean,
        callbacks: EarnConfirmCallbacks,
    ): EarnConfirmUM = EarnConfirmUM(
        title = action.confirmTitle(product.title),
        icons = icons(status, product.provider),
        amountFiat = appCurrency
            ?.let { getFiatReference(plan?.expectedAmount, status.value.fiatRate, it) }
            ?: TextReference.EMPTY,
        amountCrypto = plan?.let { amountCryptoOf(it, status.currency) } ?: TextReference.EMPTY,
        rows = confirmRows(plan?.rows.orEmpty(), appCurrency, callbacks.onInfoClick),
        notice = plan?.notice ?: action.notice,
        notifications = notifications,
        legal = legalOf(product.legal, action, callbacks.onLegalClick),
        stepLabel = signing.stepLabel,
        primary = TangemButtonUM(
            text = action.label,
            variant = TangemButton.Variant.Primary,
            size = TangemButton.Size.X12,
            isEnabled = isFeeReady &&
                isAmountValid &&
                !isPreparing &&
                notifications.none { it is NotificationUM.Error },
            isLoading = signing.isExecuting || isPreparing,
            iconEnd = walletIcon?.let { TangemIconUM.Icon(iconRes = it) },
            onClick = callbacks.onConfirm,
        ),
        isHoldToConfirm = isHoldToConfirm,
    )

    @Suppress("LongParameterList")
    fun result(
        result: EarnResult,
        txStatus: EarnTxStatus,
        status: CryptoCurrencyStatus,
        explorerUrl: String?,
        subtitle: TextReference?,
        provider: EarnProvider,
        callbacks: EarnResultCallbacks,
    ): EarnResultUM = EarnResultUM(
        icons = icons(status, provider),
        asset = result.asset,
        variant = txStatus.toVariant(),
        title = result.title,
        subtitle = subtitle,
        chip = result.chip,
        rows = result.rows.map { it.toUM(callbacks.onInfoClick) }.toImmutableList(),
        primary = result.primary?.toButton(TangemButton.Variant.Primary, callbacks.onExit)
            ?: closeButton(callbacks.onExit).takeIf { result.secondary == null },
        secondary = result.secondary?.toButton(TangemButton.Variant.Secondary, callbacks.onExit),
        explorer = explorerUrl?.takeIf { result.isExplorerShown && result.secondary == null }?.let { url ->
            EarnResultUM.ExplorerUM(
                onExploreClick = { callbacks.onExploreClick(url) },
                onShareClick = { callbacks.onShareClick(url) },
            )
        },
        onClose = { callbacks.onExit(EarnFlowExit.Done) },
    )

    private fun amountAndDate(state: EarnFlowState): TextReference? = amountAndDate(
        timestamp = state.resultTimestamp,
        amount = state.sentAmount,
        status = state.status,
        appCurrency = state.appCurrency,
    )

    /** "$2,130.88 · 2 May 2024, 09:41": the default subtitle of a result the product leaves without one. */
    fun amountAndDate(
        timestamp: Long?,
        amount: BigDecimal?,
        status: CryptoCurrencyStatus?,
        appCurrency: AppCurrency?,
    ): TextReference? {
        timestamp ?: return null
        val date = resourceReference(
            id = R.string.send_date_format,
            formatArgs = wrappedList(
                timestamp.toTimeFormat(DateTimeFormatters.dateFormatter),
                timestamp.toTimeFormat(),
            ),
        )
        appCurrency ?: return date
        amount ?: return date
        val fiat = getFiatReference(amount, status?.value?.fiatRate, appCurrency) ?: return date
        return combinedReference(fiat, stringReference(SUBTITLE_SEPARATOR), date)
    }

    /** Earnings are shown in the app currency only, so their row waits for it */
    private fun confirmRows(
        rows: List<EarnRow>,
        appCurrency: AppCurrency?,
        onInfoClick: (EarnRowInfo) -> Unit,
    ): ImmutableList<EarnRowUM> {
        val earningsText = appCurrency?.let { currency ->
            { earnings: BigDecimal -> yearlyEarningsText(earnings, currency) }
        }
        return rows.mapNotNull { row ->
            when {
                row.value !is EarnValue.YearlyFiatEarnings -> row.toUM(onInfoClick)
                earningsText != null -> row.toUM(onInfoClick, yearlyFiatEarningsText = earningsText)
                else -> null
            }
        }.toImmutableList()
    }

    /** "~$12 per year": earnings below one unit of the currency keep the cents, larger ones are whole units */
    private fun yearlyEarningsText(earnings: BigDecimal, appCurrency: AppCurrency): TextReference {
        val decimals = if (earnings < BigDecimal.ONE) CENTS else 0
        val formatted = earnings.format {
            fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol).anyDecimals(decimals)
        }
        return combinedReference(
            stringReference(StringsSigns.TILDE_SIGN),
            resourceReference(R.string.for_you_earn_per_year, wrappedList(formatted)),
        )
    }

    private fun percents(callbacks: EarnAmountCallbacks): ImmutableList<PredefinedPercentButtonUM> =
        PERCENTS.map { percent ->
            PredefinedPercentButtonUM(
                id = percent.toString(),
                label = stringReference("$percent${StringsSigns.PERCENT}"),
                onClick = { callbacks.onPercentClick(percent) },
            )
        }.toImmutableList()

    /** A remote icon falls back to the currency's own while it loads */
    private fun ImageReference.toIconState(currencyIcon: CurrencyIconState): CurrencyIconState = when (this) {
        is ImageReference.Res -> CurrencyIconState.CoinIcon(
            url = null,
            fallbackResId = resId,
            isGrayscale = false,
            shouldShowCustomBadge = false,
        )
        is ImageReference.Url -> (currencyIcon as? CurrencyIconState.CoinIcon)?.copy(url = url) ?: currencyIcon
    }

    private fun icons(status: CryptoCurrencyStatus, provider: EarnProvider) = EarnIconsUM(
        currency = iconStateConverter.convert(status.currency),
        provider = provider.icon,
    )

    /**
     * The shared card writes "2.01 ETH • $…" under the currency name, the Earn layout shows "Balance: 2.01 ETH" under
     * the symbol, or under the product and its provider's icon for a position. [source] loads after the card, so it
     * replaces the title here.
     */
    private fun AmountState.forEarnCard(
        balance: BigDecimal?,
        status: CryptoCurrencyStatus?,
        source: AccountTitleUM?,
        isBalanceHidden: Boolean,
        position: EarnFlowProduct?,
    ): AmountState {
        if (this !is AmountState.Data) return this
        return copy(
            accountTitleUM = source ?: accountTitleUM,
            tokenName = position?.title ?: status?.currency?.symbol?.let(::stringReference) ?: tokenName,
            tokenIconState = position?.provider?.icon?.toIconState(tokenIconState) ?: tokenIconState,
            availableBalanceCrypto = if (balance != null && status != null) {
                resourceReference(
                    id = R.string.common_balance,
                    formatArgs = wrappedList(
                        balance.format { crypto(status.currency, ignoreSymbolPosition = true) }
                            .orMaskWithStars(isBalanceHidden),
                    ),
                )
            } else {
                availableBalanceCrypto.orMaskWithStars(isBalanceHidden)
            },
            availableBalanceFiat = TextReference.EMPTY,
        )
    }

    private fun closeButton(onExit: (EarnFlowExit) -> Unit) = TangemButtonUM(
        text = resourceReference(R.string.common_close),
        variant = TangemButton.Variant.Primary,
        size = TangemButton.Size.X12,
        onClick = { onExit(EarnFlowExit.Done) },
    )

    private fun EarnResultButton.toButton(variant: TangemButton.Variant, onExit: (EarnFlowExit) -> Unit) =
        TangemButtonUM(text = text, variant = variant, size = TangemButton.Size.X12, onClick = { onExit(exit) })

    private fun EarnTxStatus.toVariant(): TangemStatusScreen.Variant = when {
        status == TxInfo.TransactionStatus.Failed -> TangemStatusScreen.Variant.Error
        detail is EarnStatusDetail.Returned -> TangemStatusScreen.Variant.Warning
        status == TxInfo.TransactionStatus.Unconfirmed || detail is EarnStatusDetail.AwaitingSettlement ->
            TangemStatusScreen.Variant.Info
        else -> TangemStatusScreen.Variant.Success
    }

    private companion object {
        val PERCENTS = listOf(25, 50, 75, 100)
        const val SUBTITLE_SEPARATOR = " ${StringsSigns.MIDDLE_DOT} "
        const val CENTS = 2
    }
}

internal data class EarnAmountCallbacks(
    val onPercentClick: (Int) -> Unit,
    val onSubmit: () -> Unit,
    val onHowItWorksClick: () -> Unit,
)

internal data class EarnConfirmCallbacks(
    val onInfoClick: (EarnRowInfo) -> Unit,
    val onConfirm: () -> Unit,
    val onLegalClick: (String) -> Unit,
)

internal data class EarnResultCallbacks(
    val onInfoClick: (EarnRowInfo) -> Unit,
    val onExit: (EarnFlowExit) -> Unit,
    val onExploreClick: (String) -> Unit,
    val onShareClick: (String) -> Unit,
)

/** What the screens take from the flow besides its state: the action, the product and the callbacks. */
internal data class EarnFlowScreens(
    val action: EarnFlowAction,
    val product: EarnFlowProduct,
    val clickIntents: AmountScreenClickIntents,
    val amountCallbacks: EarnAmountCallbacks,
    val confirmCallbacks: EarnConfirmCallbacks,
    val resultCallbacks: EarnResultCallbacks,
    val onFeeReload: () -> Unit,
)

private fun EarnFlowScreens.productOf(state: EarnFlowState): EarnFlowProduct =
    state.offerTitle?.let { product.copy(title = it) } ?: product

private fun legalOf(legal: EarnLegal?, action: EarnFlowAction, onClick: (String) -> Unit): EarnLegalUM? = when (legal) {
    is EarnLegal.Documents -> EarnLegalUM.Documents(
        termsOfUseUrl = legal.termsOfUseUrl,
        privacyPolicyUrl = legal.privacyPolicyUrl,
        onClick = onClick,
    )
    is EarnLegal.CuratorTerms -> if (action is Deposit) {
        val curatorTerms = resourceReference(R.string.earn_vault_curator_terms, wrappedList(legal.curatorName))
        val tangemTerms = resourceReference(R.string.common_tangem_terms)
        EarnLegalUM.Agreement(
            caption = resourceReference(
                id = R.string.earn_vault_terms_agreement,
                formatArgs = wrappedList(curatorTerms, tangemTerms),
            ),
            links = persistentListOf(
                EarnLegalLinkUM(title = curatorTerms, url = legal.curatorTermsUrl),
                EarnLegalLinkUM(title = tangemTerms, url = legal.tangemTermsUrl),
            ),
            onClick = onClick,
        )
    } else {
        null
    }
    null -> null
}

/** An estimated amount is settled later, so it is shown as approximate */
private fun amountCryptoOf(plan: EarnPlan, currency: CryptoCurrency): TextReference {
    val amount = plan.expectedAmount ?: return TextReference.EMPTY
    val symbol = plan.amountSymbol
    val formatted = amount.format {
        if (symbol == null) {
            crypto(currency, ignoreSymbolPosition = true)
        } else {
            crypto(symbol, currency.decimals, ignoreSymbolPosition = true)
        }
    }
    return stringReference(if (plan.isEstimate) "${StringsSigns.APPROXIMATE} $formatted" else formatted)
}

private val EarnFlowAction.isFromPosition: Boolean
    get() = (input as? EarnActionInput.Amount)?.source == EarnActionInput.Amount.Source.Position