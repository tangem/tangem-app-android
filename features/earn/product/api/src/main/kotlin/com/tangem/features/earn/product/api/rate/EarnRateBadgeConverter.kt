package com.tangem.features.earn.product.api.rate

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.utils.converter.Converter
import javax.inject.Inject

class EarnRateBadgeConverter @Inject constructor() : Converter<EarnProductRate, TextReference> {

    override fun convert(value: EarnProductRate): TextReference {
        val badgeRes = when (value.type) {
            EarnRateType.APR -> R.string.staking_apr_earn_badge
            EarnRateType.APY -> R.string.yield_module_earn_badge
        }
        return resourceReference(badgeRes, wrappedList(value.fraction.formatEarnRate()))
    }

    fun convertOrNotAvailable(rate: EarnProductRate?, type: EarnRateType): TextReference {
        if (rate != null) return convert(rate)

        val labelRes = when (type) {
            EarnRateType.APR -> R.string.staking_details_apr
            EarnRateType.APY -> R.string.staking_details_apy
        }
        return combinedReference(
            resourceReference(labelRes),
            stringReference(" "),
            resourceReference(R.string.token_market_metrics_no_data),
        )
    }
}