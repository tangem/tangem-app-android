package com.tangem.features.earn.product.api.product

import androidx.annotation.DrawableRes
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnType
import com.tangem.utils.StringsSigns
import com.tangem.core.ui.R as CoreUiR

data class EarnProductRowUM(
    val title: TextReference,
    @DrawableRes val logoRes: Int,
    val subtitle: TextReference,
)

/**
 * The backend sends Lending on Aave as the only `vault` item and sends neither its product name nor its risk,
 * so both follow from the type. Once Gauntlet vaults come with their own data, narrow this to the rows without it.
 */
fun EarnToken.toProductRowUM(): EarnProductRowUM? = when (type) {
    EarnType.VAULT -> EarnProductRowUM(
        title = resourceReference(R.string.earn_product_asset_lending, wrappedList(tokenSymbol)),
        logoRes = CoreUiR.drawable.img_aave_22,
        subtitle = combinedReference(
            resourceReference(R.string.common_vaults),
            stringReference(" ${StringsSigns.DOT} "),
            EarnRisk.Low.title(),
        ),
    )
    EarnType.STAKING,
    EarnType.YIELD,
    -> null
}