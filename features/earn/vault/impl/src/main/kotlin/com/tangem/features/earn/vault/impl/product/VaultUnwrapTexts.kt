package com.tangem.features.earn.vault.impl.product

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList

internal object VaultUnwrapTexts {

    val button: TextReference = resourceReference(R.string.earn_vault_unwrap_button)

    val youUnwrap: TextReference = resourceReference(R.string.earn_vault_unwrap_you_unwrap)

    val rate: TextReference = resourceReference(R.string.common_rate)

    val failedTitle: TextReference = resourceReference(R.string.earn_vault_unwrap_failed_title)

    fun title(wrappedSymbol: String): TextReference =
        resourceReference(R.string.earn_vault_unwrap_title, wrappedList(wrappedSymbol))

    fun noticeTitle(wrappedSymbol: String): TextReference =
        resourceReference(R.string.earn_vault_unwrap_notice_title, wrappedList(wrappedSymbol))

    fun noticeDescription(amount: String, fiat: String, coinSymbol: String, isHotWallet: Boolean): TextReference =
        resourceReference(
            id = if (isHotWallet) {
                R.string.earn_vault_unwrap_notice_text_one_step
            } else {
                R.string.earn_vault_unwrap_notice_text_card_tap
            },
            formatArgs = wrappedList(amount, fiat, coinSymbol),
        )

    fun rateValue(wrappedSymbol: String, coinSymbol: String): TextReference =
        resourceReference(R.string.earn_vault_unwrap_rate_value, wrappedList(wrappedSymbol, coinSymbol))

    fun unwrapping(amount: String): TextReference =
        resourceReference(R.string.earn_vault_unwrapping_title, wrappedList(amount))

    fun unwrapped(amount: String): TextReference =
        resourceReference(R.string.transaction_history_unwrapped, wrappedList(amount))

    fun failedSubtitle(wrappedSymbol: String): TextReference =
        resourceReference(R.string.earn_vault_unwrap_failed_text, wrappedList(wrappedSymbol))

    fun inProgressSubtitle(coinSymbol: String): TextReference =
        resourceReference(R.string.earn_vault_unwrap_in_progress, wrappedList(coinSymbol))
}