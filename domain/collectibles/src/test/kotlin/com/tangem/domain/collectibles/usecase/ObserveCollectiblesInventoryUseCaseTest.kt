package com.tangem.domain.collectibles.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.CollectiblesModelFactory.createInventoryItem
import com.tangem.domain.collectibles.CollectiblesModelFactory.userWalletId
import com.tangem.domain.collectibles.models.CollectibleInventoryListType
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant

internal class ObserveCollectiblesInventoryUseCaseTest {

    private val repository: CollectiblesInventoryRepository = mockk()

    private val useCase = ObserveCollectiblesInventoryUseCase(repository)

    private val older = createInventoryItem(
        nftAddress = "older",
        buybackExpiresAt = Instant.parse("2026-11-20T10:00:00Z"),
    )
    private val newer = createInventoryItem(
        nftAddress = "newer",
        buybackExpiresAt = Instant.parse("2026-11-21T10:00:00Z"),
    )
    private val noExpiry = createInventoryItem(nftAddress = "no_expiry", hasBuyback = true)
    private val collected = createInventoryItem(nftAddress = "collected")

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN cards with and without offers WHEN with buyback THEN only offered cards newest first and undated last`() = runTest {
        // Arrange
        every { repository.observe(userWalletId) } returns flowOf(listOf(older, collected, noExpiry, newer).right())

        // Act
        val actual = useCase(userWalletId, CollectibleInventoryListType.WITH_BUYBACK).first()

        // Assert
        assertThat(actual).isEqualTo(listOf(newer, older, noExpiry).right())
    }

    @Test
    fun `GIVEN cards with and without offers WHEN without buyback THEN only cards without offer by card name`() =
        runTest {
            // Arrange
            val zapdos = createInventoryItem(nftAddress = "zapdos", cardName = "Zapdos")
            val abra = createInventoryItem(nftAddress = "abra", cardName = "abra")
            val byName = createInventoryItem(nftAddress = "by_name", name = "Mew", cardName = null)
            every { repository.observe(userWalletId) } returns flowOf(listOf(zapdos, older, byName, abra).right())

            // Act
            val actual = useCase(userWalletId, CollectibleInventoryListType.WITHOUT_BUYBACK).first()

            // Assert
            assertThat(actual).isEqualTo(listOf(abra, byName, zapdos).right())
        }

    @Test
    fun `GIVEN load failed WHEN invoke THEN error passes through`() = runTest {
        // Arrange
        val error = CollectiblesError.Api(IllegalStateException("moralis"))
        every { repository.observe(userWalletId) } returns flowOf(error.left())

        // Act
        val actual = useCase(userWalletId, CollectibleInventoryListType.WITHOUT_BUYBACK).first()

        // Assert
        assertThat(actual).isEqualTo(error.left())
    }
}