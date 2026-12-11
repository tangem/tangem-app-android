package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PredictionSellRefusal
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CheckPredictionSellRefusalUseCaseTest {

    private val positionsRepository: PolymarketPositionsRepository = mockk()

    private val useCase = CheckPredictionSellRefusalUseCase(positionsRepository = positionsRepository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(positionsRepository)
    }

    @Test
    fun `GIVEN the position is still held WHEN a sell is refused THEN the position is returned`() = runTest {
        // Arrange
        val position = mockk<PolymarketPosition.Open>()
        coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns position.right()

        // Act
        val actual = useCase(addresses = ADDRESSES, positionId = POSITION_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionSellRefusal.Held(position = position))
    }

    @Test
    fun `GIVEN the position is no longer held WHEN a sell is refused THEN it is not held`() = runTest {
        // Arrange
        coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns null.right()

        // Act
        val actual = useCase(addresses = ADDRESSES, positionId = POSITION_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionSellRefusal.NotHeld)
    }

    @Test
    fun `GIVEN the position cannot be re-read WHEN a sell is refused THEN it is unread`() = runTest {
        // Arrange
        coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
            PolymarketPositionsError.Network.left()

        // Act
        val actual = useCase(addresses = ADDRESSES, positionId = POSITION_ID)

        // Assert
        assertThat(actual).isEqualTo(PredictionSellRefusal.Unread)
    }

    private companion object {
        val ADDRESSES = PolymarketAddresses("owner", "deposit", UserWalletId("011"))
        val POSITION_ID = PolymarketPositionId(conditionId = "condition", assetId = "asset")
    }
}