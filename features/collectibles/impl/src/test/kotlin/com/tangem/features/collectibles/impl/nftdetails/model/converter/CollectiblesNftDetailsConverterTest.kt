package com.tangem.features.collectibles.impl.nftdetails.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.nftdetails.ui.state.CollectiblesNftDetailsUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaDuration

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesNftDetailsConverterTest {

    @Test
    fun `GIVEN an ungraded card without name attributes WHEN convert THEN title is empty and no rows`() {
        // Arrange
        val item = createItem(nft = createNft(year = null, serialNumber = null, cardName = null, grade = null, insuredValue = null))

        // Act
        val actual = CollectiblesNftDetailsConverter.convert(item, now = NOW)

        // Assert
        assertThat(actual.title).isEmpty()
        assertThat(actual.details).isEmpty()
    }

    @Test
    fun `GIVEN a graded card WHEN convert THEN title is year serial and name and rows follow the grade`() {
        // Arrange
        val item = createItem(nft = createNft())

        // Act
        val actual = CollectiblesNftDetailsConverter.convert(item, now = NOW)

        // Assert
        assertThat(actual.title).isEqualTo("2002 #88/105 Unown T")
        assertThat(actual.details.map { it.label }).containsExactly(
            resourceReference(R.string.collectibles_card_details_grading_company),
            resourceReference(R.string.collectibles_card_details_grade),
            resourceReference(R.string.collectibles_card_details_grading_id),
            resourceReference(R.string.collectibles_card_details_insured_value),
        ).inOrder()
        assertThat(actual.details.map { it.value }.take(3)).containsExactly("CGC", "MINT 9", "#6165560022").inOrder()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a buyback offer WHEN convert THEN buyback is shown unless its window is over`(model: BuybackModel) {
        // Arrange
        val item = createItem(buybackOffer = model.offer)

        // Act
        val actual = CollectiblesNftDetailsConverter.convert(item, now = NOW).buyback

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class BuybackModel(
        val offer: CollectibleBuybackOffer?,
        val expected: CollectiblesNftDetailsUM.BuybackUM?,
    )

    private fun provideTestModels() = listOf(
        BuybackModel(offer = null, expected = null),
        BuybackModel(offer = createOffer(expiresAt = NOW.minusSeconds(1)), expected = null),
        BuybackModel(
            offer = createOffer(expiresAt = null),
            expected = CollectiblesNftDetailsUM.BuybackUM(timeLeft = null, buttonText = BUYBACK_BUTTON_TEXT),
        ),
        BuybackModel(
            offer = createOffer(expiresAt = NOW.plus(45.minutes.toJavaDuration())),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = resourceReference(
                    id = R.string.collectibles_card_details_buyback_available_minutes,
                    formatArgs = wrappedList(45L),
                ),
                buttonText = BUYBACK_BUTTON_TEXT,
            ),
        ),
        BuybackModel(
            offer = createOffer(expiresAt = NOW.plus((48.hours + 24.minutes).toJavaDuration())),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = resourceReference(
                    id = R.string.collectibles_card_details_buyback_available_hours,
                    formatArgs = wrappedList(48L, 24),
                ),
                buttonText = BUYBACK_BUTTON_TEXT,
            ),
        ),
    )

    private fun createOffer(expiresAt: Instant?) =
        CollectibleBuybackOffer(amount = BUYBACK_AMOUNT, expiresAt = expiresAt)

    private fun createItem(nft: CollectibleNft = createNft(), buybackOffer: CollectibleBuybackOffer? = null) =
        CollectibleInventoryItem(nft = nft, buybackOffer = buybackOffer)

    private fun createNft(
        year: String? = "2002",
        serialNumber: String? = "88/105",
        cardName: String? = "Unown T",
        grade: CollectibleNft.Grade? = CollectibleNft.Grade(
            company = "CGC",
            value = "9",
            label = "MINT 9",
            id = "6165560022",
            gemrate = "g9",
        ),
        insuredValue: BigDecimal? = BigDecimal("13"),
    ) = CollectibleNft(
        nftAddress = "nft_1",
        type = CollectibleNft.Type.CARD,
        name = "2002 Pokemon Neo Destiny Unown T",
        description = null,
        cardName = cardName,
        serialNumber = serialNumber,
        year = year,
        set = null,
        grade = grade,
        insuredValue = insuredValue,
        rarity = null,
        frontImageUrl = null,
        backImageUrl = null,
    )

    private companion object {
        val BUYBACK_AMOUNT = BigDecimal("11.05")
        val BUYBACK_BUTTON_TEXT = resourceReference(
            id = R.string.collectibles_card_details_accept_buyback_button,
            formatArgs = wrappedList(BUYBACK_AMOUNT.formatUsd()),
        )
        val NOW: Instant = Instant.parse("2026-11-20T10:00:00Z")
    }
}