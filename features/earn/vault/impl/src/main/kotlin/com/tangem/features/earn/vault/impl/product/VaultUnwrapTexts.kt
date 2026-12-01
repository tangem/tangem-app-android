package com.tangem.features.earn.vault.impl.product

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference

// Temporary plain text until the unwrap texts move to Lokalise.
internal object VaultUnwrapTexts {

    val button: TextReference = stringReference("Unwrap")

    val youUnwrap: TextReference = stringReference("You unwrap")

    val rate: TextReference = stringReference("Rate")

    val failedTitle: TextReference = stringReference("Unwrap failed")

    fun title(wrappedSymbol: String): TextReference = stringReference("Unwrap $wrappedSymbol")

    fun noticeTitle(coinSymbol: String): TextReference = stringReference("You have wrapped $coinSymbol to unwrap")

    fun noticeDescription(amount: String, fiat: String?, coinSymbol: String): TextReference {
        val held = if (fiat == null) amount else "$amount ($fiat)"
        return stringReference("$held is in your wallet. Unwrap it to $coinSymbol")
    }

    fun rateValue(wrappedSymbol: String, coinSymbol: String): TextReference =
        stringReference("1 $wrappedSymbol = 1 $coinSymbol")

    fun unwrapping(amount: String): TextReference = stringReference("Unwrapping $amount")

    fun unwrapped(amount: String): TextReference = stringReference("Unwrapped $amount")

    fun failedSubtitle(wrappedSymbol: String): TextReference =
        stringReference("Your $wrappedSymbol is still in your wallet. Please try again later.")

    fun inProgressSubtitle(coinSymbol: String): TextReference =
        stringReference("Your $coinSymbol will arrive in a few minutes")
}