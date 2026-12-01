package com.tangem.datasource.api.marketing.models

import kotlinx.serialization.Serializable

/** Cached campaigns response plus its ETag, persisted per [CampaignDto.type] for revalidation. */
@Serializable
data class MarketingCampaignsCacheEntry(
    val eTag: String?,
    val response: MarketingCampaignsResponse,
)