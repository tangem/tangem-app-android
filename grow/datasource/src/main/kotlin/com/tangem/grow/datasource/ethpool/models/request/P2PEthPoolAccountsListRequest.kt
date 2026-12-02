package com.tangem.grow.datasource.ethpool.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/**
 * Request body for POST /api/v1/staking/pool/{network}/vaults/{vaultAddress}/accounts/list
 *
 * Batch fetch of staking balances for multiple delegator addresses within a single vault.
 * Limit: up to 255 addresses per request. Addresses are deduplicated server-side.
 */
@Serializable
@JsonClass(generateAdapter = true)
data class P2PEthPoolAccountsListRequest(
    @Json(name = "delegatorAddresses")
    val delegatorAddresses: List<String>,
)