package com.tangem.features.collectibles.impl.packopening.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.features.collectibles.impl.createOpenedPack
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.features.collectibles.impl.common.ui.rewardcard.state.RewardCardAccent
import com.tangem.features.collectibles.impl.packopening.ui.state.RewardCardUM

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesRewardCardConverterTest {

    @Test
    fun `GIVEN an opened pack WHEN convert THEN the card reads its fields`() {
        // Arrange
        val pack = createOpenedPack()

        // Act
        val actual = CollectiblesRewardCardConverter.convert(pack = pack)

        // Assert
        assertThat(actual).isEqualTo(
            RewardCardUM(
                rarity = resourceReference(R.string.collectibles_open_pack_pull_uncommon),
                accent = RewardCardAccent.Green,
                title = "2024 #216 Pikachu",
                subtitle = "PSA 10 • $62.00",
                frontImageUrl = "https://tangem.com/front.png",
                backImageUrl = "https://tangem.com/back.png",
            ),
        )
    }

    @Test
    fun `GIVEN a pack without edition details WHEN convert THEN the title is the card name`() {
        // Arrange
        val pack = createOpenedPack(serialNumber = null, year = null)

        // Act
        val actual = CollectiblesRewardCardConverter.convert(pack = pack)

        // Assert
        assertThat(actual.title).isEqualTo("Pikachu")
    }

    @Test
    fun `GIVEN an ungraded pack WHEN convert THEN the subtitle is the insured value`() {
        // Arrange
        val pack = createOpenedPack(gradingCompany = null, gradeNum = null)

        // Act
        val actual = CollectiblesRewardCardConverter.convert(pack = pack)

        // Assert
        assertThat(actual.subtitle).isEqualTo("$62.00")
    }

    @Test
    fun `GIVEN no insured value WHEN convert THEN the subtitle is the grade`() {
        // Arrange
        val pack = createOpenedPack(insuredValue = null)

        // Act
        val actual = CollectiblesRewardCardConverter.convert(pack = pack)

        // Assert
        assertThat(actual.subtitle).isEqualTo("PSA 10")
    }

    @ParameterizedTest
    @ProvideTestModels
    fun rarity(model: RarityModel) {
        // Arrange
        val pack = createOpenedPack(rarity = model.rarity)

        // Act
        val actual = CollectiblesRewardCardConverter.convert(pack = pack)

        // Assert
        assertThat(actual.rarity to actual.accent).isEqualTo(model.expected to model.expectedAccent)
    }

    private fun provideTestModels() = listOf(
        RarityModel(
            rarity = CollectibleRarity.COMMON,
            expected = resourceReference(R.string.collectibles_open_pack_pull_common),
            expectedAccent = RewardCardAccent.Neutral,
        ),
        RarityModel(
            rarity = CollectibleRarity.UNCOMMON,
            expected = resourceReference(R.string.collectibles_open_pack_pull_uncommon),
            expectedAccent = RewardCardAccent.Green,
        ),
        RarityModel(
            rarity = CollectibleRarity.RARE,
            expected = resourceReference(R.string.collectibles_open_pack_pull_rare),
            expectedAccent = RewardCardAccent.Blue,
        ),
        RarityModel(
            rarity = CollectibleRarity.EPIC,
            expected = resourceReference(R.string.collectibles_open_pack_pull_epic),
            expectedAccent = RewardCardAccent.Violet,
        ),
        RarityModel(
            rarity = null,
            expected = resourceReference(R.string.collectibles_open_pack_pull_common),
            expectedAccent = RewardCardAccent.Neutral,
        ),
    )

    internal data class RarityModel(
        val rarity: CollectibleRarity?,
        val expected: TextReference,
        val expectedAccent: RewardCardAccent,
    )
}