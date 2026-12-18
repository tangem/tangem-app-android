package com.tangem.features.collectibles.impl.nftdetails.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.features.collectibles.impl.common.buyback.BuybackState
import com.tangem.features.collectibles.impl.common.formatter.CollectibleCardNameFormatter
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.nftdetails.ui.state.CollectiblesNftDetailsUM
import com.tangem.features.collectibles.impl.nftdetails.ui.state.CollectiblesNftDetailsUM.BuybackUM
import com.tangem.features.collectibles.impl.nftdetails.ui.state.CollectiblesNftDetailsUM.DetailRowUM
import com.tangem.utils.StringsSigns.NUMBER_SIGN
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

internal class CollectiblesNftDetailsConverter(
    private val isHotWallet: Boolean,
    private val isOwned: Boolean,
) {

    fun convert(
        nft: CollectibleNft?,
        buyback: BuybackState,
        cardAspect: Float?,
        now: Instant,
    ): CollectiblesNftDetailsUM {
        if (nft == null) return CollectiblesNftDetailsUM.Loading

        return convertContent(nft = nft, buyback = buyback, cardAspect = cardAspect, now = now)
    }

    private fun convertContent(
        nft: CollectibleNft,
        buyback: BuybackState,
        cardAspect: Float?,
        now: Instant,
    ): CollectiblesNftDetailsUM.Content {
        val price = nft.insuredValue.formatUsd(isDecimalsOptional = false)

        return CollectiblesNftDetailsUM.Content(
            frontImageUrl = nft.images.front,
            backImageUrl = nft.images.back,
            thumbnailUrl = nft.images.thumbnail,
            title = CollectibleCardNameFormatter.title(
                year = nft.year,
                serialNumber = nft.serialNumber,
                cardName = nft.cardName,
            ),
            subtitle = CollectibleCardNameFormatter.subtitle(
                grade = CollectibleCardNameFormatter.grade(
                    gradingCompany = nft.grade?.company,
                    gradeNum = nft.grade?.value,
                ),
                insuredValue = price,
            ),
            details = convertDetails(nft = nft, price = price),
            buyback = convertBuyback(state = buyback, now = now),
            physicalDelivery = convertPhysicalDelivery(buyback),
            cardAspect = cardAspect,
        )
    }

    private fun convertDetails(nft: CollectibleNft, price: String) = listOfNotNull(
        nft.grade?.company?.let { company ->
            DetailRowUM(
                label = resourceReference(R.string.collectibles_card_details_grading_company),
                value = stringReference(company),
            )
        },
        (nft.grade?.label ?: nft.grade?.value)?.let { grade ->
            DetailRowUM(
                label = resourceReference(R.string.collectibles_card_details_grade),
                value = stringReference(grade),
            )
        },
        nft.rarity?.let { rarity ->
            DetailRowUM(
                label = resourceReference(R.string.collectibles_card_details_rarity),
                value = resourceReference(rarity.labelRes()),
            )
        },
        nft.grade?.id?.let { id ->
            DetailRowUM(
                label = resourceReference(R.string.collectibles_card_details_grading_id),
                value = stringReference("$NUMBER_SIGN$id"),
            )
        },
        nft.insuredValue?.let {
            DetailRowUM(
                label = resourceReference(R.string.collectibles_card_details_insured_value),
                value = stringReference(price),
            )
        },
    ).toImmutableList()

    private fun CollectibleRarity.labelRes(): Int = when (this) {
        CollectibleRarity.COMMON -> R.string.collectibles_machine_tier_common
        CollectibleRarity.UNCOMMON -> R.string.collectibles_machine_tier_uncommon
        CollectibleRarity.RARE -> R.string.collectibles_machine_tier_rare
        CollectibleRarity.EPIC -> R.string.collectibles_machine_tier_epic
    }

    private fun convertPhysicalDelivery(buyback: BuybackState): CollectiblesNftDetailsUM.PhysicalDeliveryUM? {
        if (!isOwned) return null

        return CollectiblesNftDetailsUM.PhysicalDeliveryUM(isEnabled = buyback !is BuybackState.InProgress)
    }

    private fun convertBuyback(state: BuybackState, now: Instant): BuybackUM? = when (state) {
        BuybackState.Unavailable -> null
        is BuybackState.Available -> convertOffer(offer = state.offer, isLoading = false, now = now)
        is BuybackState.InProgress -> convertOffer(offer = state.offer, isLoading = true, now = now)
    }

    private fun convertOffer(offer: CollectibleBuybackOffer, isLoading: Boolean, now: Instant): BuybackUM {
        val expiresAt = offer.expiresAt
        val isExpired = expiresAt != null && !expiresAt.isAfter(now)
        // A sale started before the window closed keeps its spinner: leaving the screen mid-sale is blocked
        val isEnabled = isLoading || !isExpired

        val timeLeft = expiresAt
            ?.takeIf { it.isAfter(now) }
            ?.let { (it.toEpochMilli() - now.toEpochMilli()).milliseconds }

        return BuybackUM(
            timeLeft = timeLeft?.let(::convertTimeLeft),
            buttonText = if (isEnabled) {
                resourceReference(
                    id = R.string.collectibles_card_details_accept_buyback_button,
                    formatArgs = wrappedList(offer.amount.formatUsd()),
                )
            } else {
                resourceReference(R.string.collectibles_open_pack_buyback_unavailable)
            },
            isLoading = isLoading,
            isEnabled = isEnabled,
            isHotWallet = isHotWallet,
        )
    }

    private fun convertTimeLeft(timeLeft: Duration): TextReference = when {
        timeLeft < 1.minutes -> resourceReference(R.string.collectibles_card_details_buyback_available_under_minute)
        timeLeft < 1.hours -> resourceReference(
            id = R.string.collectibles_card_details_buyback_available_minutes,
            formatArgs = wrappedList(timeLeft.inWholeMinutes),
        )
        else -> timeLeft.toComponents { hours, minutes, _, _ ->
            resourceReference(
                id = R.string.collectibles_card_details_buyback_available_hours,
                formatArgs = wrappedList(hours, minutes),
            )
        }
    }
}