package com.tangem.features.collectibles.impl.inventory.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.features.collectibles.impl.common.formatter.CollectibleCardNameFormatter
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryRefreshTrigger
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryTab
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM.ContentUM
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM.ItemUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

internal class CollectiblesInventoryContentConverter(
    private val onCardClick: (nftAddress: String) -> Unit,
    private val onReloadClick: () -> Unit,
) {

    fun convert(
        tab: CollectiblesInventoryTab,
        items: InventoryItems,
        isLoadFailed: Boolean,
        refreshTrigger: CollectiblesInventoryRefreshTrigger?,
        now: Instant,
    ): ContentUM = when {
        items == null && isLoadFailed -> ContentUM.Error(
            message = resourceReference(R.string.collectibles_inventory_load_error),
            isReloading = refreshTrigger == CollectiblesInventoryRefreshTrigger.Reload,
            onReloadClick = onReloadClick,
        )
        items == null -> ContentUM.Loading
        items.isEmpty() && refreshTrigger == CollectiblesInventoryRefreshTrigger.Initial -> ContentUM.Loading
        items.isEmpty() -> ContentUM.Empty(message = convertEmptyMessage(tab))
        else -> ContentUM.Items(items = convertItems(tab = tab, items = items, now = now))
    }

    fun convertSearch(items: List<CollectibleInventoryItem>, now: Instant): ContentUM {
        return if (items.isEmpty()) {
            ContentUM.Empty(message = resourceReference(R.string.collectibles_main_search_empty))
        } else {
            ContentUM.Items(items = items.map { item -> convertCard(item = item, now = now) }.toImmutableList())
        }
    }

    private fun convertEmptyMessage(tab: CollectiblesInventoryTab) = when (tab) {
        CollectiblesInventoryTab.Buyback -> resourceReference(R.string.collectibles_inventory_buyback_empty)
        CollectiblesInventoryTab.Collection -> resourceReference(R.string.collectibles_inventory_collection_empty)
    }

    private fun convertItems(
        tab: CollectiblesInventoryTab,
        items: List<CollectibleInventoryItem>,
        now: Instant,
    ): ImmutableList<ItemUM> {
        val cards = items.map { item -> convertCard(item = item, now = now) }
        return (listOfNotNull(convertInfo(tab)) + cards).toImmutableList()
    }

    private fun convertInfo(tab: CollectiblesInventoryTab) = when (tab) {
        CollectiblesInventoryTab.Buyback -> ItemUM.Info(
            text = resourceReference(R.string.collectibles_inventory_buyback_description),
        )
        CollectiblesInventoryTab.Collection -> null
    }

    private fun convertCard(item: CollectibleInventoryItem, now: Instant): ItemUM.Card {
        val nft = item.nft
        val grade = CollectibleCardNameFormatter.grade(gradingCompany = nft.grade?.company, gradeNum = nft.grade?.value)

        return ItemUM.Card(
            id = nft.nftAddress,
            imageUrl = nft.images.thumbnail,
            title = stringReference(
                CollectibleCardNameFormatter.title(
                    year = nft.year,
                    serialNumber = nft.serialNumber,
                    cardName = nft.cardName,
                ),
            ),
            price = stringReference(nft.insuredValue.formatUsd()),
            grade = stringReference(grade.orEmpty()),
            timeLeft = item.buybackOffer?.expiresAt?.let { expiresAt -> convertTimeLeft(expiresAt, now) },
            onClick = { onCardClick(nft.nftAddress) },
        )
    }

    private fun convertTimeLeft(expiresAt: Instant, now: Instant): TextReference {
        if (!expiresAt.isAfter(now)) return resourceReference(R.string.collectibles_inventory_timer_expired)

        return convertTimeLeft((expiresAt.toEpochMilli() - now.toEpochMilli()).milliseconds)
    }

    private fun convertTimeLeft(timeLeft: Duration): TextReference = when {
        timeLeft < 1.minutes -> resourceReference(R.string.collectibles_inventory_timer_under_minute)
        timeLeft < 1.hours -> resourceReference(
            id = R.string.collectibles_inventory_timer_minutes,
            formatArgs = wrappedList(timeLeft.inWholeMinutes),
        )
        else -> timeLeft.toComponents { hours, minutes, _, _ ->
            resourceReference(
                id = R.string.collectibles_inventory_timer_hours,
                formatArgs = wrappedList(hours, minutes),
            )
        }
    }
}