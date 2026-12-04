package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionReadError
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetPolymarketPositionUseCaseTest {

    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()
    private val repository: PolymarketPositionsRepository = mockk()

    private val useCase = GetPolymarketPositionUseCase(deriveAddresses = deriveAddresses, repository = repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(deriveAddresses, repository)
    }

    @Test
    fun `GIVEN a held position WHEN invoked THEN returns it`() = runTest {
        // Arrange
        val position: PolymarketPosition.Open = mockk()
        coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns ADDRESSES
        coEvery { repository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns position.right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, positionId = POSITION_ID)

        // Assert
        assertThat(actual).isEqualTo(position.right())
    }

    @Test
    fun `GIVEN no held position WHEN invoked THEN returns null`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns ADDRESSES
        coEvery { repository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns null.right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, positionId = POSITION_ID)

        // Assert
        assertThat(actual).isEqualTo(null.right())
    }

    @Test
    fun `GIVEN a failed read WHEN invoked THEN returns the positions error`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns ADDRESSES
        coEvery { repository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
            PolymarketPositionsError.Network.left()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, positionId = POSITION_ID)

        // Assert
        assertThat(actual).isEqualTo(PolymarketPositionReadError.Positions(PolymarketPositionsError.Network).left())
    }

    @Test
    fun `GIVEN no stored addresses WHEN invoked THEN fails without prompting or reading the position`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns null

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, positionId = POSITION_ID)

        // Assert
        assertThat(actual).isEqualTo(PolymarketPositionReadError.NoStoredAddresses.left())
        coVerify(exactly = 0) { deriveAddresses.invoke(any()) }
        coVerify(exactly = 0) { repository.getPosition(any(), any()) }
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val ADDRESSES = PolymarketAddresses("owner", "deposit", USER_WALLET_ID)
        val POSITION_ID = PolymarketPositionId(conditionId = "condition", assetId = "asset")
    }
}