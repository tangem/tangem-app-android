package com.tangem.features.collectibles.impl.nftdetails.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.features.collectibles.impl.common.buyback.BuybackState
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.createInventoryNft
import com.tangem.features.collectibles.impl.nftdetails.ui.state.CollectiblesNftDetailsUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.time.Instant
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaDuration

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesNftDetailsConverterTest {

    @Test
    fun `GIVEN no card yet WHEN convert THEN loading`() {
        // Act
        val actual = CollectiblesNftDetailsConverter(isHotWallet = false, isOwned = true).convert(
            nft = null,
            buyback = BuybackState.Unavailable,
            cardAspect = null,
            now = NOW,
        )

        // Assert
        assertThat(actual).isEqualTo(CollectiblesNftDetailsUM.Loading)
    }

    @Test
    fun `GIVEN a card and its aspect WHEN convert THEN content carries the aspect`() {
        // Act
        val actual = convertContent(nft = createInventoryNft(), cardAspect = CARD_ASPECT)

        // Assert
        assertThat(actual.cardAspect).isEqualTo(CARD_ASPECT)
    }

    @Test
    fun `GIVEN an ungraded card without name attributes WHEN convert THEN title is empty and no rows`() {
        // Arrange
        val nft =
            createInventoryNft(year = null, serialNumber = null, cardName = null, grade = null, insuredValue = null)

        // Act
        val actual = convertContent(nft = nft)

        // Assert
        assertThat(actual.title).isEmpty()
        assertThat(actual.details).isEmpty()
    }

    @Test
    fun `GIVEN a graded card WHEN convert THEN title is year serial and name and rows follow the grade`() {
        // Act
        val actual = convertContent(nft = createInventoryNft())

        // Assert
        assertThat(actual.title).isEqualTo("2002 #88/105 Unown T")
        assertThat(actual.details.map { it.label }).containsExactly(
            resourceReference(R.string.collectibles_card_details_grading_company),
            resourceReference(R.string.collectibles_card_details_grade),
            resourceReference(R.string.collectibles_card_details_grading_id),
            resourceReference(R.string.collectibles_card_details_insured_value),
        ).inOrder()
        assertThat(actual.details.map { it.value }.take(3)).containsExactly(
            stringReference("CGC"),
            stringReference("MINT 9"),
            stringReference("#6165560022"),
        ).inOrder()
    }

    @Test
    fun `GIVEN a whole insured value WHEN convert THEN subtitle and insured value row keep the cents`() {
        // Act
        val actual = convertContent(nft = createInventoryNft(insuredValue = BigDecimal("3500")))

        // Assert
        assertThat(actual.subtitle).isEqualTo("CGC 9 • $3,500.00")
        assertThat(actual.details.last().value).isEqualTo(stringReference("$3,500.00"))
    }

    @Test
    fun `GIVEN a card with a rarity WHEN convert THEN rarity goes between grade and grading id`() {
        // Act
        val actual = convertContent(nft = createInventoryNft(rarity = CollectibleRarity.UNCOMMON))

        // Assert
        assertThat(actual.details.map { it.label }).containsExactly(
            resourceReference(R.string.collectibles_card_details_grading_company),
            resourceReference(R.string.collectibles_card_details_grade),
            resourceReference(R.string.collectibles_card_details_rarity),
            resourceReference(R.string.collectibles_card_details_grading_id),
            resourceReference(R.string.collectibles_card_details_insured_value),
        ).inOrder()
        assertThat(actual.details[2].value).isEqualTo(resourceReference(R.string.collectibles_machine_tier_uncommon))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a buyback state WHEN convert THEN buyback is shown and disabled once expired`(model: BuybackModel) {
        // Act
        val actual = convertContent(nft = createInventoryNft(), buyback = model.state, isHotWallet = model.isHotWallet)
            .buyback

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("providePhysicalDeliveryModels")
    fun `GIVEN ownership and a buyback state WHEN convert THEN physical delivery follows them`(
        model: PhysicalDeliveryModel,
    ) {
        // Act
        val actual = convertContent(nft = createInventoryNft(), buyback = model.buyback, isOwned = model.isOwned)
            .physicalDelivery

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class PhysicalDeliveryModel(
        val isOwned: Boolean,
        val buyback: BuybackState,
        val expected: CollectiblesNftDetailsUM.PhysicalDeliveryUM?,
    )

    private fun providePhysicalDeliveryModels() = listOf(
        PhysicalDeliveryModel(isOwned = false, buyback = BuybackState.Unavailable, expected = null),
        PhysicalDeliveryModel(
            isOwned = true,
            buyback = BuybackState.Unavailable,
            expected = CollectiblesNftDetailsUM.PhysicalDeliveryUM(isEnabled = true),
        ),
        PhysicalDeliveryModel(
            isOwned = true,
            buyback = BuybackState.Available(createOffer(expiresAt = null)),
            expected = CollectiblesNftDetailsUM.PhysicalDeliveryUM(isEnabled = true),
        ),
        PhysicalDeliveryModel(
            isOwned = true,
            buyback = BuybackState.InProgress(createOffer(expiresAt = null)),
            expected = CollectiblesNftDetailsUM.PhysicalDeliveryUM(isEnabled = false),
        ),
    )

    data class BuybackModel(
        val state: BuybackState,
        val expected: CollectiblesNftDetailsUM.BuybackUM?,
        val isHotWallet: Boolean = false,
    )

    private fun provideTestModels() = listOf(
        BuybackModel(state = BuybackState.Unavailable, expected = null),
        BuybackModel(
            state = BuybackState.Available(createOffer(expiresAt = null)),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = null,
                buttonText = BUYBACK_BUTTON_TEXT,
                isLoading = false,
                isEnabled = true,
                isHotWallet = true,
            ),
            isHotWallet = true,
        ),
        BuybackModel(
            state = BuybackState.Available(createOffer(expiresAt = NOW.minusSeconds(1))),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = null,
                buttonText = resourceReference(R.string.collectibles_open_pack_buyback_unavailable),
                isLoading = false,
                isEnabled = false,
                isHotWallet = false,
            ),
        ),
        BuybackModel(
            state = BuybackState.InProgress(createOffer(expiresAt = NOW.minusSeconds(1))),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = null,
                buttonText = BUYBACK_BUTTON_TEXT,
                isLoading = true,
                isEnabled = true,
                isHotWallet = false,
            ),
        ),
        BuybackModel(
            state = BuybackState.Available(createOffer(expiresAt = null)),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = null,
                buttonText = BUYBACK_BUTTON_TEXT,
                isLoading = false,
                isEnabled = true,
                isHotWallet = false,
            ),
        ),
        BuybackModel(
            state = BuybackState.InProgress(createOffer(expiresAt = null)),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = null,
                buttonText = BUYBACK_BUTTON_TEXT,
                isLoading = true,
                isEnabled = true,
                isHotWallet = false,
            ),
        ),
        BuybackModel(
            state = BuybackState.Available(createOffer(expiresAt = NOW.plus(45.minutes.toJavaDuration()))),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = resourceReference(
                    id = R.string.collectibles_card_details_buyback_available_minutes,
                    formatArgs = wrappedList(45L),
                ),
                buttonText = BUYBACK_BUTTON_TEXT,
                isLoading = false,
                isEnabled = true,
                isHotWallet = false,
            ),
        ),
        BuybackModel(
            state = BuybackState.Available(
                createOffer(expiresAt = NOW.plus((48.hours + 24.minutes).toJavaDuration())),
            ),
            expected = CollectiblesNftDetailsUM.BuybackUM(
                timeLeft = resourceReference(
                    id = R.string.collectibles_card_details_buyback_available_hours,
                    formatArgs = wrappedList(48L, 24),
                ),
                buttonText = BUYBACK_BUTTON_TEXT,
                isLoading = false,
                isEnabled = true,
                isHotWallet = false,
            ),
        ),
    )

    private fun convertContent(
        nft: CollectibleNft,
        buyback: BuybackState = BuybackState.Unavailable,
        cardAspect: Float? = null,
        isHotWallet: Boolean = false,
        isOwned: Boolean = true,
    ) = CollectiblesNftDetailsConverter(isHotWallet = isHotWallet, isOwned = isOwned).convert(
        nft = nft,
        buyback = buyback,
        cardAspect = cardAspect,
        now = NOW,
    )
        as CollectiblesNftDetailsUM.Content

    private fun createOffer(expiresAt: Instant?) =
        CollectibleBuybackOffer(amount = BUYBACK_AMOUNT, expiresAt = expiresAt)

    private companion object {
        val BUYBACK_AMOUNT = BigDecimal("11.05")
        val BUYBACK_BUTTON_TEXT = resourceReference(
            id = R.string.collectibles_card_details_accept_buyback_button,
            formatArgs = wrappedList(BUYBACK_AMOUNT.formatUsd()),
        )
        const val CARD_ASPECT = 1.4f
        val NOW: Instant = Instant.parse("2026-11-20T10:00:00Z")
    }
}