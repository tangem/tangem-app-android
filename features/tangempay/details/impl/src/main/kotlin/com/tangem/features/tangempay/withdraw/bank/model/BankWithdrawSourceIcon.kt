package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.components.currency.icon.CurrencyIconState

/**
 * The money account tokens sit on a custom derivation path, which marks them custom. The off-ramp names every token it
 * takes, so the custom-token badge would only put a grey dot on the icon.
 */
internal object BankWithdrawSourceIcon {

    private val converter = CryptoCurrencyToIconStateConverter(shouldGrayscaleTestnet = false)

    fun create(source: BankWithdrawSource): CurrencyIconState =
        converter.convert(source.token).copySealed(showCustomBadge = false)
}