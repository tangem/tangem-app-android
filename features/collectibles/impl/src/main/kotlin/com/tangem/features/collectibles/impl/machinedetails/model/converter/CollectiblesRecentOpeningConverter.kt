package com.tangem.features.collectibles.impl.machinedetails.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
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
            owner = resourceReference(
                id = R.string.collectibles_machine_recent_openings_owner,
                formatArgs = wrappedList(value.ownerAddress.shorten()),
            ),
            value = TangemBadgeUM(
                text = stringReference(nft.insuredValue.formatUsd()),
                status = nft.rarity.toBadgeStatus(),
                size = TangemBadge.Size.X4,
            ),
            openedAgo = formatOpenedAgo(value.openedAt),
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

    private fun formatOpenedAgo(openedAt: Instant): TextReference {
        val elapsed = Duration.between(openedAt, now).coerceAtLeast(Duration.ZERO)
        return when {
            elapsed.toMinutes() < 1 -> agoReference(R.plurals.common_seconds_time_ago_short, elapsed.seconds)
            elapsed.toHours() < 1 -> agoReference(R.plurals.common_minutes_time_ago_short, elapsed.toMinutes())
            elapsed.toDays() < 1 -> agoReference(R.plurals.common_hours_time_ago, elapsed.toHours())
            else -> agoReference(R.plurals.common_days_time_ago_short, elapsed.toDays())
        }
    }

    private fun agoReference(id: Int, amount: Long): TextReference {
        val count = amount.toInt()
        return pluralReference(id = id, count = count, formatArgs = wrappedList(count))
    }

    private companion object {
        const val ADDRESS_START_LENGTH = 5
        const val ADDRESS_END_LENGTH = 4
    }
}