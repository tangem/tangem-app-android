package com.tangem.features.earn.vault.impl.product

import androidx.compose.ui.text.SpanStyle
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.SpanStyleReference
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.styledStringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import java.math.BigInteger

@Suppress("TooManyFunctions")
internal object VaultTexts {

    val curator: TextReference = resourceReference(R.string.earn_product_details_curator)

    val curatorNameStyle = SpanStyleReference { SpanStyle(color = TangemTheme.colors3.text.primary) }

    val depositsPaused: TextReference = resourceReference(R.string.earn_vault_deposits_paused)

    val withdrawalsPaused: TextReference = resourceReference(R.string.earn_vault_withdrawals_paused)

    val previousTransactionProcessing: TextReference =
        resourceReference(R.string.earn_vault_previous_transaction_processing)

    val unitsLocked: TextReference = resourceReference(R.string.earn_vault_units_locked)

    val vaultUnavailable: TextReference = resourceReference(R.string.earn_vault_unavailable)

    val unwrapNotWorth: TextReference = resourceReference(R.string.earn_vault_unwrap_not_worth_text)

    val depositOnceTitle: TextReference = resourceReference(R.string.earn_vault_how_it_works_deposit_once_title)

    val curatedTitle: TextReference = resourceReference(R.string.earn_vault_how_it_works_curated_title)

    val alwaysYoursTitle: TextReference = resourceReference(R.string.earn_vault_how_it_works_always_yours_title)

    val alwaysYoursText: TextReference = resourceReference(R.string.earn_vault_how_it_works_always_yours_text)

    const val FALLBACK_VAULT_NAME = "Enhanced Yield"

    /** Not translated, like the network names it stands in for */
    private const val MAINNET = "Mainnet"

    val withdrawalFailedTitle: TextReference = resourceReference(R.string.earn_vault_withdrawal_failed_title)

    val outcomeUnknownMessage: TextReference = resourceReference(R.string.earn_vault_outcome_unknown_message)

    val depositFailedMessage: TextReference = resourceReference(R.string.lending_deposit_failed_message)

    val withdrawalFailedMessage: TextReference = resourceReference(R.string.earn_vault_withdrawal_failed_message)

    val withdrawalReturnedTitle: TextReference = resourceReference(R.string.earn_vault_withdrawal_returned_title)

    fun withdrawalInstantSubtitle(amount: String): TextReference =
        resourceReference(R.string.earn_vault_withdrawal_instant_notice, wrappedList(amount))

    fun withdrawalQueuedPeriod(hours: Int): TextReference =
        pluralReference(R.plurals.earn_vault_withdrawal_period_up_to, hours, wrappedList(hours))

    fun withdrawalQueuedSubtitle(hours: Int): TextReference =
        pluralReference(R.plurals.earn_vault_withdrawal_queued_notice, hours, wrappedList(hours))

    fun unitsLockedUntil(dateTime: String): TextReference =
        resourceReference(R.string.earn_vault_units_locked_until, wrappedList(dateTime))

    fun depositing(amount: String): TextReference =
        resourceReference(R.string.earn_vault_depositing_title, wrappedList(amount))

    fun depositingSubtitle(symbol: String, account: TextReference, vaultName: String): TextReference =
        resourceReference(R.string.earn_vault_depositing_subtitle, wrappedList(symbol, account, vaultName))

    fun depositedSubtitle(vaultName: String): TextReference =
        resourceReference(R.string.earn_vault_deposited_subtitle, wrappedList(vaultName))

    fun withdrawalReturned(amount: String, vaultName: String): TextReference =
        resourceReference(R.string.earn_vault_withdrawal_returned_message, wrappedList(amount, vaultTitle(vaultName)))

    fun gasLimitTooLow(required: BigInteger): TextReference =
        resourceReference(R.string.lending_error_gas_limit_too_low, wrappedList(required.toString()))

    fun withdrawAfterDeposit(lock: String): TextReference =
        resourceReference(R.string.earn_vault_withdraw_after_deposit, wrappedList(lock))

    fun unwrapPendingSubtitle(wrappedSymbol: String, coinSymbol: String, pageName: String): TextReference =
        resourceReference(R.string.earn_vault_unwrap_pending, wrappedList(wrappedSymbol, coinSymbol, pageName))

    fun managementFeeValue(fee: String): TextReference =
        resourceReference(R.string.earn_vault_management_fee_value, wrappedList(fee))

    fun managementFeeInfo(fee: String): TextReference =
        resourceReference(R.string.earn_vault_management_fee_info, wrappedList(fee))

    fun withdrawalsValue(hours: Int): TextReference =
        pluralReference(R.plurals.earn_vault_withdrawals_expected_within, hours, wrappedList(hours))

    fun withdrawalsInfo(hours: Int): TextReference =
        pluralReference(R.plurals.earn_vault_withdrawals_info, hours, wrappedList(hours))

    fun depositOnceText(curator: String): TextReference =
        resourceReference(R.string.earn_vault_how_it_works_deposit_once_text, wrappedList(curator))

    fun curatedText(curator: String, symbol: String): TextReference =
        resourceReference(R.string.earn_vault_how_it_works_curated_text, wrappedList(curator, symbol))

    fun curatedFootnote(curator: String): TextReference = resourceReference(
        id = R.string.earn_vault_how_it_works_curated_by,
        formatArgs = wrappedList(styledStringReference(value = curator, spanStyleReference = curatorNameStyle)),
    )

    fun feesText(performanceFee: String): TextReference =
        resourceReference(R.string.earn_vault_how_it_works_fee_text, wrappedList(performanceFee))

    fun feesWithManagementFeeText(performanceFee: String, managementFee: String): TextReference =
        resourceReference(R.string.earn_vault_how_it_works_fees_text, wrappedList(performanceFee, managementFee))

    fun takeItBackText(hours: Int, lock: String?): TextReference = withLock(
        text = pluralReference(R.plurals.earn_vault_how_it_works_take_it_back_text, hours, wrappedList(hours)),
        lock = lock,
    )

    fun takeItBackInstantText(lock: String?): TextReference = withLock(
        text = resourceReference(R.string.earn_vault_how_it_works_take_it_back_instant_text),
        lock = lock,
    )

    fun vaultTitle(name: String): TextReference = resourceReference(R.string.earn_vault_info_title, wrappedList(name))

    /** "Ethereum in Ethereum" reads as a typo: a coin named as its network is held "in Mainnet" (product decision) */
    fun vaultSubtitle(currency: CryptoCurrency): TextReference {
        val place = currency.network.name.takeIf { it != currency.name } ?: MAINNET
        return resourceReference(R.string.earn_vault_info_subtitle, wrappedList(currency.name, place))
    }

    fun lockNotice(lock: String, timeLeft: String): TextReference = combinedReference(
        resourceReference(R.string.earn_vault_lock_notice, wrappedList(lock)),
        stringReference("\n"),
        lockTimeLeft(timeLeft),
    )

    fun lockTimeLeft(timeLeft: String): TextReference =
        resourceReference(R.string.earn_vault_lock_time_left, wrappedList(timeLeft))

    private fun withLock(text: TextReference, lock: String?): TextReference = if (lock == null) {
        text
    } else {
        combinedReference(
            text,
            stringReference(" "),
            resourceReference(R.string.earn_vault_how_it_works_lock_text, wrappedList(lock)),
        )
    }
}

/** The backend names a market after its token, which every vault screen already shows next to the name */
internal val VaultMarketState.vaultName: String
    get() = market.name.removePrefix("${market.token.symbol} ")