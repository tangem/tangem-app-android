package com.tangem.features.earn.vault.impl.product

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList

// Temporary plain text until [REDACTED_TASK_KEY] moves these texts to Lokalise.
internal object VaultTexts {

    val curator: TextReference = stringReference("Curator")

    val withdrawalInProgress: TextReference = stringReference("Withdrawal in progress")

    val depositsPaused: TextReference = stringReference("Deposits are paused by the provider.")

    val withdrawalsPaused: TextReference = stringReference("Withdrawals are paused by the provider.")

    val previousTransactionProcessing: TextReference =
        stringReference("Your previous vault transaction is still processing. Try again once it is confirmed.")

    val unitsLocked: TextReference =
        stringReference("Funds from your recent deposit can't be withdrawn yet. Try again later.")

    val chooseAmountTitle: TextReference = stringReference("You choose the amount")

    val moneyWorksTitle: TextReference = stringReference("Your money starts working")

    val feesTitle: TextReference = stringReference("Simple fees")

    val watchItGrowText: TextReference = stringReference("Your vault balance grows as the strategies earn yield.")

    val takeItBackInstantText: TextReference =
        stringReference("Withdraw whenever you like. Withdrawals are usually instant.")

    fun managementFeeValue(fee: String): TextReference = stringReference("$fee a year")

    fun managementFeeInfo(fee: String): TextReference = stringReference(
        "$fee per year, calculated on the value of your vault position. The fee accrues over time.",
    )

    fun withdrawalsValue(withdrawal: TextReference): TextReference =
        combinedReference(stringReference("Expected within "), withdrawal)

    fun withdrawalsInfo(withdrawal: TextReference): TextReference = combinedReference(
        stringReference("Withdrawals are expected to complete within "),
        withdrawal,
        stringReference(
            ". Smaller withdrawals may be instant. Timing can vary with vault liquidity and market conditions.",
        ),
    )

    fun chooseAmountText(symbol: String): TextReference =
        stringReference("Pick how much $symbol to deposit. The rest stays in your wallet, untouched.")

    fun curatorText(curator: String): TextReference = stringReference(
        "$curator, the vault curator, puts it to work across DeFi strategies. Any yield is compounded. " +
            "Nothing to manage.",
    )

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

    fun minutes(count: Int): TextReference = stringReference(if (count == 1) "1 minute" else "$count minutes")

    fun hours(count: Int): TextReference = pluralReference(R.plurals.common_hours, count, wrappedList(count))
}