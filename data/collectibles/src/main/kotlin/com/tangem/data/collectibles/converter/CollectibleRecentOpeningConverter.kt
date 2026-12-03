package com.tangem.data.collectibles.converter

import com.tangem.domain.collectibles.models.CollectibleRecentOpening
import com.tangem.grow.datasource.collectibles.models.response.RecentWinnersResponse.RecentWinnerDTO
import com.tangem.utils.converter.Converter
import java.time.Instant

internal class CollectibleRecentOpeningConverter(
    private val nftConverter: CollectiblesNftDtoConverter,
) : Converter<RecentWinnerDTO, CollectibleRecentOpening> {

    override fun convert(value: RecentWinnerDTO) = CollectibleRecentOpening(
        nft = nftConverter.convert(value.nft),
        ownerAddress = value.winner,
        openedAt = Instant.parse(value.timestamp),
    )
}