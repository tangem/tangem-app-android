package com.tangem.features.collectibles.impl.common.analytics

import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.OpenedCollectiblePack
import java.math.BigDecimal

internal data class CollectiblesCardAnalyticsParams(
    val year: String?,
    val serialNumber: String?,
    val insuredValue: BigDecimal?,
    val gradingCompany: String?,
) {

    companion object {

        fun from(pack: OpenedCollectiblePack) = CollectiblesCardAnalyticsParams(
            year = pack.year,
            serialNumber = pack.serialNumber,
            insuredValue = pack.insuredValue,
            gradingCompany = pack.gradingCompany,
        )

        fun from(nft: CollectibleNft) = CollectiblesCardAnalyticsParams(
            year = nft.year,
            serialNumber = nft.serialNumber,
            insuredValue = nft.insuredValue,
            gradingCompany = nft.grade?.company,
        )
    }
}