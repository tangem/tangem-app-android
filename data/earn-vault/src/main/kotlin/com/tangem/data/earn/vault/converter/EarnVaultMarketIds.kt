package com.tangem.data.earn.vault.converter

import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionDto

internal fun EarnVaultPositionDto.marketId() = EarnVaultMarketId(vaultId = vaultId, networkId = network)

internal fun EarnVaultMarketDto.marketId() = EarnVaultMarketId(vaultId = vaultId, networkId = network)