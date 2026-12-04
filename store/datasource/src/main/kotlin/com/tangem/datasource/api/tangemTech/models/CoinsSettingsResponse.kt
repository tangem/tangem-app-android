package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class CoinsSettingsResponse(
    @Json(name = "staking") val staking: StakingSettingsDTO?,
)

@Serializable
@JsonClass(generateAdapter = true)
data class StakingSettingsDTO(
    @Json(name = "vaults") val vaults: List<VaultSettingsDTO> = emptyList(),
)

@Serializable
@JsonClass(generateAdapter = true)
data class VaultSettingsDTO(
    @Json(name = "vaultAddress") val vaultAddress: String,
    @Json(name = "limit") val limit: SerializedBigDecimal?,
    @Json(name = "coefficient") val coefficient: SerializedBigDecimal?,
)