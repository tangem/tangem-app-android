package com.tangem.features.collectibles.impl.packopening.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.domain.collectibles.models.OpenedCollectiblePack
import com.tangem.features.collectibles.impl.common.formatter.CollectibleCardNameFormatter
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.common.ui.rewardcard.state.RewardCardAccent
import com.tangem.features.collectibles.impl.packopening.ui.state.RewardCardUM

/** The won card as the reward shows it. */
internal object CollectiblesRewardCardConverter {

    fun convert(pack: OpenedCollectiblePack): RewardCardUM {
        return RewardCardUM(
            rarity = pack.rarity.toLabel(),
            accent = pack.rarity.toAccent(),
            title = CollectibleCardNameFormatter.title(
                year = pack.year,
                serialNumber = pack.serialNumber,
                cardName = pack.cardName,
            ),
            subtitle = CollectibleCardNameFormatter.subtitle(
                grade = CollectibleCardNameFormatter.grade(
                    gradingCompany = pack.gradingCompany,
                    gradeNum = pack.gradeNum,
                ),
                insuredValue = pack.insuredValue?.formatUsd(isDecimalsOptional = false),
            ),
            frontImageUrl = pack.images.front,
            backImageUrl = pack.images.back,
        )
    }

    private fun CollectibleRarity?.toLabel(): TextReference = resourceReference(
        when (this) {
            CollectibleRarity.COMMON, null -> R.string.collectibles_open_pack_pull_common
            CollectibleRarity.UNCOMMON -> R.string.collectibles_open_pack_pull_uncommon
            CollectibleRarity.RARE -> R.string.collectibles_open_pack_pull_rare
            CollectibleRarity.EPIC -> R.string.collectibles_open_pack_pull_epic
        },
    )

    private fun CollectibleRarity?.toAccent(): RewardCardAccent = when (this) {
        CollectibleRarity.COMMON, null -> RewardCardAccent.Neutral
        CollectibleRarity.UNCOMMON -> RewardCardAccent.Green
        CollectibleRarity.RARE -> RewardCardAccent.Blue
        CollectibleRarity.EPIC -> RewardCardAccent.Violet
    }
}