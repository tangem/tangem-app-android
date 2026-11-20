package com.tangem.domain.collectibles.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.CollectiblesModelFactory.createInventoryItem
import com.tangem.domain.collectibles.CollectiblesModelFactory.userWalletId
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Instant
import java.time.temporal.ChronoUnit

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SearchCollectiblesInventoryUseCaseTest {

    private val repository: CollectiblesInventoryRepository = mockk()

    private val useCase = SearchCollectiblesInventoryUseCase(repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a card WHEN query matches a searchable field THEN card is found`(model: FieldModel) = runTest {
        // Arrange
        val miss = createInventoryItem(nftAddress = "miss", name = "Charizard")
        every { repository.observe(userWalletId) } returns flowOf(listOf(model.item, miss).right())

        // Act
        val actual = useCase(userWalletId, query = " ${model.query} ").first()

        // Assert
        assertThat(actual).containsExactly(model.item)
    }

    @Test
    fun `GIVEN found cards WHEN invoke THEN open windows by closest end then the rest by card name`() = runTest {
        // Arrange
        val late = createInventoryItem(
            nftAddress = "late",
            name = "Unown A",
            buybackExpiresAt = Instant.now().plus(3, ChronoUnit.DAYS),
        )
        val soon = createInventoryItem(
            nftAddress = "soon",
            name = "Unown Z",
            buybackExpiresAt = Instant.now().plus(1, ChronoUnit.DAYS),
        )
        val noOffer = createInventoryItem(nftAddress = "no_offer", name = "Unown E")
        val expired = createInventoryItem(
            nftAddress = "expired",
            name = "Unown C",
            buybackExpiresAt = Instant.now().minus(1, ChronoUnit.DAYS),
        )
        val openEnded = createInventoryItem(nftAddress = "open_ended", name = "unown D", hasBuyback = true)
        val byCardName = createInventoryItem(nftAddress = "by_card_name", name = "Unown Y", cardName = "Unown B")
        every { repository.observe(userWalletId) } returns
            flowOf(listOf(noOffer, expired, late, openEnded, byCardName, soon).right())

        // Act
        val actual = useCase(userWalletId, query = "unown").first()

        // Assert
        assertThat(actual).containsExactly(soon, late, byCardName, expired, openEnded, noOffer).inOrder()
    }

    @Test
    fun `GIVEN load failed WHEN invoke THEN nothing is found`() = runTest {
        // Arrange
        every { repository.observe(userWalletId) } returns flowOf(CollectiblesError.Api(IllegalStateException()).left())

        // Act
        val actual = useCase(userWalletId, query = "unown").first()

        // Assert
        assertThat(actual).isEmpty()
    }

    data class FieldModel(val query: String, val item: CollectibleInventoryItem)

    private fun provideTestModels() = listOf(
        FieldModel(query = "neo destiny", item = createInventoryItem(name = "2002 Pokemon Neo Destiny Unown T")),
        FieldModel(query = "common 88", item = createInventoryItem(name = null, description = "Unown T Common 88/105")),
        FieldModel(query = "UNOWN", item = createInventoryItem(name = null, cardName = "Unown T")),
        FieldModel(query = "g9", item = createInventoryItem(name = null, grade = createGrade(gemrate = "g9"))),
        FieldModel(query = "cgc", item = createInventoryItem(name = null, grade = createGrade(company = "CGC"))),
        FieldModel(query = "unlimited", item = createInventoryItem(name = null, set = "Neo Destiny - Unlimited")),
        FieldModel(query = "2002", item = createInventoryItem(name = null, year = "2002")),
    )

    private fun createGrade(company: String = "PSA", gemrate: String? = null) = CollectibleNft.Grade(
        company = company,
        value = null,
        label = null,
        id = null,
        gemrate = gemrate,
    )
}