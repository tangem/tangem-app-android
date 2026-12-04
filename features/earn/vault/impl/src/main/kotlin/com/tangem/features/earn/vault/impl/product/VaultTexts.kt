package com.tangem.features.earn.vault.impl.product

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList

// Temporary plain text until [REDACTED_TASK_KEY] moves these texts to Lokalise.
@Suppress("TooManyFunctions")
internal object VaultTexts {

    val curator: TextReference = stringReference("Curator")

    val depositsPaused: TextReference = stringReference("Deposits are paused by the provider.")

    val withdrawalsPaused: TextReference = stringReference("Withdrawals are paused by the provider.")

    val previousTransactionProcessing: TextReference =
        stringReference("Your previous vault transaction is still processing. Try again once it is confirmed.")

    val unitsLocked: TextReference =
        stringReference("Funds from your recent deposit can't be withdrawn yet. Try again later.")

    val vaultUnavailable: TextReference = stringReference("This vault is unavailable right now. Try again later.")

    val takeItBackInstantText: TextReference =
        stringReference("Withdraw whenever you like. Withdrawals are usually instant.")

    val depositOnceTitle: TextReference = stringReference("Deposit once")

    val curatedTitle: TextReference = stringReference("Professionally curated")

    val alwaysYoursTitle: TextReference = stringReference("Always yours")

    val alwaysYoursText: TextReference =
        stringReference("Self-custodial. Your assets stay on-chain and only your card can move them.")

    const val FALLBACK_VAULT_NAME = "ETH Enhanced Yield"

    val withdrawalFailedTitle: TextReference = stringReference("Withdrawal failed")

    val outcomeUnknownMessage: TextReference = stringReference(
        "We couldn't confirm your transaction. Check your balance in a few minutes before trying again.",
    )

    val depositFailedMessage: TextReference = stringReference("We couldn't deposit your assets. Please try again.")

    val withdrawalFailedMessage: TextReference = stringReference(
        "We couldn't complete your withdrawal. Your funds are safe and still earning in the vault. " +
            "Please try again later.",
    )

    val withdrawalReturnedTitle: TextReference = stringReference("Withdrawal returned")

    val withdrawalInstantSubtitle: TextReference = stringReference("This withdrawal will be instant.")

    val withdrawalQueuedPeriod: TextReference = stringReference("Up to 72 hours")

    val withdrawalQueuedSubtitle: TextReference = stringReference("Withdrawals may take up to 72 hours")

    fun unitsLockedUntil(time: String): TextReference =
        stringReference("Funds from your recent deposit can't be withdrawn until $time. Try again later.")

    fun depositing(amount: String): TextReference = stringReference("Depositing $amount")

    fun depositingSubtitle(symbol: String, account: TextReference, vaultName: String): TextReference =
        combinedReference(
            stringReference("Your $symbol in "),
            account,
            stringReference(" is being deposited into the $vaultName Vault, this may take a few minutes"),
        )

    fun depositedSubtitle(vaultName: String): TextReference = stringReference("Now earning in the $vaultName Vault")

    fun withdrawalReturned(amount: String, vaultName: String): TextReference =
        stringReference("$amount is back in $vaultName.")

    fun withdrawAfterDeposit(lock: TextReference): TextReference =
        combinedReference(stringReference("You can withdraw "), lock, stringReference(" after this deposit"))

    fun unwrapPendingSubtitle(wrappedSymbol: String): TextReference =
        stringReference("You received $wrappedSymbol. Unwrap it to ETH on the Ethereum page.")

    fun managementFeeValue(fee: String): TextReference = stringReference("$fee a year")

    fun managementFeeInfo(fee: String): TextReference = stringReference(
        "$fee per year, calculated on the value of your vault position. The fee accrues over time.",
    )

    fun withdrawalsValue(withdrawal: TextReference): TextReference =
        combinedReference(stringReference("Expected within "), withdrawal)

    fun withdrawalsInfo(withdrawal: TextReference): TextReference = combinedReference(
        stringReference("Withdrawals may take up to "),
        withdrawal,
        stringReference(
            ". Smaller withdrawals may be instant. Timing can vary with vault liquidity and market conditions.",
        ),
    )

    fun depositOnceText(curator: String): TextReference =
        stringReference("One tap of your card. $curator takes it from there.")

    fun curatedText(curator: String, symbol: String): TextReference = stringReference(
        "$curator runs an audited $symbol strategy with strict risk limits. Your $symbol stays $symbol.",
    )

    fun curatedFootnote(curator: String): TextReference = stringReference("Audited strategy curated by $curator")

    fun feesText(performanceFee: String): TextReference =
        stringReference("A $performanceFee performance fee is taken from the yield you earn.")

    fun feesWithManagementFeeText(performanceFee: String, managementFee: String): TextReference = stringReference(
        "A $performanceFee performance fee is taken from the yield you earn, " +
            "and a $managementFee yearly management fee from your vault position.",
    )

    fun takeItBackText(withdrawal: TextReference): TextReference = combinedReference(
        stringReference("Withdraw whenever you like. A withdrawal completes within "),
        withdrawal,
        stringReference("."),
    )

    fun takeItBackWithLockText(withdrawal: TextReference, lock: TextReference): TextReference = combinedReference(
        stringReference("Withdraw whenever you like. A withdrawal completes within "),
        withdrawal,
        stringReference(". After each deposit, withdrawals are locked for "),
        lock,
        stringReference("."),
    )

    fun takeItBackInstantWithLockText(lock: TextReference): TextReference = combinedReference(
        stringReference(
            "Withdraw whenever you like. Withdrawals are usually instant. " +
                "After each deposit, withdrawals are locked for ",
        ),
        lock,
        stringReference("."),
    )

    fun vaultTitle(name: String): TextReference = stringReference("$name Vault")

    fun vaultSubtitle(currencyName: String, networkName: String): TextReference =
        stringReference("$currencyName in $networkName")

    fun lockNotice(lock: TextReference, minutesLeft: Int): TextReference = combinedReference(
        stringReference("Withdrawals are locked for "),
        lock,
        stringReference(" after each deposit.\n"),
        lockTimeLeft(minutesLeft),
    )

    fun lockTimeLeft(minutesLeft: Int): TextReference = stringReference("Approximate time: $minutesLeft min.")

    fun minutes(count: Int): TextReference = stringReference(if (count == 1) "1 minute" else "$count minutes")

    fun hours(count: Int): TextReference = pluralReference(R.plurals.common_hours, count, wrappedList(count))
}