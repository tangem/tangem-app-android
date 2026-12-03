package com.tangem.features.collectibles.impl.machinedetails.model.converter

import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.domain.collectibles.models.CollectibleRecentOpening
import com.tangem.features.collectibles.impl.common.formatter.CollectibleCardNameFormatter
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.utils.converter.Converter
import java.time.Duration
import java.time.Instant

/**
 * @property now the moment "opened ago" is counted from
 * @property onOpeningClick opens the collectible's details by its mint address
 */
internal class CollectiblesRecentOpeningConverter(
    private val now: Instant,
    private val onOpeningClick: (nftAddress: String) -> Unit,
) : Converter<CollectibleRecentOpening, CollectiblesMachineDetailsUM.RecentOpeningUM> {

    override fun convert(value: CollectibleRecentOpening): CollectiblesMachineDetailsUM.RecentOpeningUM {
        val nft = value.nft
        return CollectiblesMachineDetailsUM.RecentOpeningUM(
            id = nft.nftAddress,
            imageUrl = nft.images.thumbnail,
            title = stringReference(
                CollectibleCardNameFormatter.title(
                    year = nft.year,
                    serialNumber = nft.serialNumber,
                    cardName = nft.cardName,
                ),
            ),
            // TODO([REDACTED_TASK_KEY]): replace with a Lokalise key
            owner = stringReference("by ${value.ownerAddress.shorten()}"),
            value = TangemBadgeUM(
                text = stringReference(nft.insuredValue.formatUsd()),
                status = nft.rarity.toBadgeStatus(),
                size = TangemBadge.Size.X4,
            ),
            openedAgo = stringReference(formatOpenedAgo(value.openedAt)),
            onClick = { onOpeningClick(nft.nftAddress) },
        )
    }

    private fun String.shorten(): String {
        if (length <= ADDRESS_START_LENGTH + ADDRESS_END_LENGTH) return this
        return "${take(ADDRESS_START_LENGTH)}...${takeLast(ADDRESS_END_LENGTH)}"
    }

    /** Tinted like the tier cards of the machine: common is neutral, epic is violet. */
    private fun CollectibleRarity?.toBadgeStatus(): TangemBadge.Status = when (this) {
        CollectibleRarity.UNCOMMON -> TangemBadge.Status.Success
        CollectibleRarity.RARE -> TangemBadge.Status.Info
        CollectibleRarity.EPIC -> TangemBadge.Status.Violet
        CollectibleRarity.COMMON,
        null,
        -> TangemBadge.Status.Neutral
    }

    // TODO([REDACTED_TASK_KEY]): replace with Lokalise plurals
    private fun formatOpenedAgo(openedAt: Instant): String {
        val elapsed = Duration.between(openedAt, now).coerceAtLeast(Duration.ZERO)
        return when {
            elapsed.toMinutes() < 1 -> "${elapsed.seconds}s ago"
            elapsed.toHours() < 1 -> "${elapsed.toMinutes()}m ago"
            elapsed.toDays() < 1 -> "${elapsed.toHours()}h ago"
            else -> "${elapsed.toDays()}d ago"
        }
    }

    private companion object {
        const val ADDRESS_START_LENGTH = 5
        const val ADDRESS_END_LENGTH = 4
    }
}