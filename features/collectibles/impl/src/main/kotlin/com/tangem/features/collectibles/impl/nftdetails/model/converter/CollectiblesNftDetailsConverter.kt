package com.tangem.features.collectibles.impl.nftdetails.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNft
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
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toKotlinDuration
import java.time.Duration as JavaDuration

internal object CollectiblesNftDetailsConverter {

    fun convert(item: CollectibleInventoryItem, now: Instant = Instant.now()): CollectiblesNftDetailsUM.Content {
        val nft = item.nft
        val price = nft.insuredValue.formatUsd()

        return CollectiblesNftDetailsUM.Content(
            frontImageUrl = nft.frontImageUrl,
            backImageUrl = nft.backImageUrl,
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
            buyback = item.buybackOffer?.let { offer -> convertBuyback(offer = offer, now = now) },
            cardAspect = null,
        )
    }

    private fun convertDetails(nft: CollectibleNft, price: String) = listOfNotNull(
        nft.grade?.company?.let { company ->
            DetailRowUM(label = resourceReference(R.string.collectibles_card_details_grading_company), value = company)
        },
        (nft.grade?.label ?: nft.grade?.value)?.let { grade ->
            DetailRowUM(label = resourceReference(R.string.collectibles_card_details_grade), value = grade)
        },
        nft.grade?.id?.let { id ->
            DetailRowUM(
                label = resourceReference(R.string.collectibles_card_details_grading_id),
                value = "$NUMBER_SIGN$id",
            )
        },
        nft.insuredValue?.let {
            DetailRowUM(label = resourceReference(R.string.collectibles_card_details_insured_value), value = price)
        },
    ).toImmutableList()

    private fun convertBuyback(offer: CollectibleBuybackOffer, now: Instant): BuybackUM? {
        val timeLeft = offer.expiresAt?.let { expiresAt -> JavaDuration.between(now, expiresAt).toKotlinDuration() }
        if (timeLeft != null && !timeLeft.isPositive()) return null

        return BuybackUM(
            timeLeft = timeLeft?.let(::convertTimeLeft),
            buttonText = resourceReference(
                id = R.string.collectibles_card_details_accept_buyback_button,
                formatArgs = wrappedList(offer.amount.formatUsd()),
            ),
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