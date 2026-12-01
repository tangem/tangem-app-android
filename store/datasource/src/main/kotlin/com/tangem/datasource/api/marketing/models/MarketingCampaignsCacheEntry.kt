package com.tangem.datasource.api.marketing.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Cached campaigns response plus its ETag, persisted per [CampaignDto.type] for revalidation. */
@Serializable
data class MarketingCampaignsCacheEntry(
    @SerialName("eTag") val eTag: String?,
    @SerialName("response") val response: MarketingCampaignsResponse,
)