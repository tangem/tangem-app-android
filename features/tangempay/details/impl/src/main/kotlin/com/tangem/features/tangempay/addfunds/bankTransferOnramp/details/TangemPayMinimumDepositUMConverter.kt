package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.formatFiatAmount
import com.tangem.utils.converter.Converter

internal object TangemPayMinimumDepositUMConverter : Converter<BankCredentials, TextReference?> {

    override fun convert(value: BankCredentials): TextReference? {
        val limits = value.amountLimits ?: return null
        return stringReference(limits.min.formatFiatAmount(currencyCode = limits.currency))
    }
}