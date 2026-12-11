package com.tangem.features.earn.product.api.product

import androidx.annotation.DrawableRes
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnTokenVault
import com.tangem.domain.models.earn.EarnType
import com.tangem.utils.StringsSigns
import com.tangem.core.ui.R as CoreUiR

/** @property logoRes null when the curator has no logo in the app: the row keeps the token icon then */
data class EarnProductRowUM(
    val title: TextReference,
    @DrawableRes val logoRes: Int?,
    val subtitle: TextReference,
)

/**
 * `/earn/markets` sends Lending on Aave as a `vault` item without its product name and risk, so both follow from the
 * type. A row the vault feature adds carries its own name and risk.
 */
fun EarnToken.toProductRowUM(): EarnProductRowUM? = when (type) {
    EarnType.VAULT -> vault?.let(::vaultRow) ?: lendingOnAaveRow(tokenSymbol)
    EarnType.STAKING,
    EarnType.YIELD,
    -> null
}

private fun lendingOnAaveRow(tokenSymbol: String) = EarnProductRowUM(
    title = resourceReference(R.string.earn_product_asset_lending, wrappedList(tokenSymbol)),
    logoRes = CoreUiR.drawable.img_aave_22,
    subtitle = vaultsSubtitle(EarnRisk.Low),
)

private fun vaultRow(vault: EarnTokenVault) = EarnProductRowUM(
    title = stringReference(vault.name),
    logoRes = CoreUiR.drawable.img_gauntlet_22.takeIf { vault.isGauntlet },
    subtitle = vaultsSubtitle(vault.risk.toEarnRisk()),
)

private fun vaultsSubtitle(risk: EarnRisk?): TextReference {
    val vaults = resourceReference(R.string.common_vaults)
    if (risk == null) return vaults
    return combinedReference(vaults, stringReference(" ${StringsSigns.DOT} "), risk.title())
}