package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PredictionTradingPermission
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetPredictionTradingPermissionUseCaseTest {

    private val checkGeoblock: CheckPolymarketGeoblockUseCase = mockk()

    private val useCase = GetPredictionTradingPermissionUseCase(checkGeoblock = checkGeoblock)

    @BeforeEach
    fun resetMocks() {
        clearMocks(checkGeoblock)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun invoke(model: PermissionModel) = runTest {
        // Arrange
        coEvery { checkGeoblock() } returns model.geoblock

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class PermissionModel(
        val geoblock: Either<PolymarketOnboardingError, PolymarketGeoblock>,
        val expected: PredictionTradingPermission,
    )

    private fun provideTestModels() = listOf(
        PermissionModel(
            geoblock = PolymarketGeoblock.ALLOWED.right(),
            expected = PredictionTradingPermission.ALLOWED,
        ),
        PermissionModel(
            geoblock = PolymarketGeoblock.BLOCKED.right(),
            expected = PredictionTradingPermission.RESTRICTED,
        ),
        PermissionModel(
            geoblock = PolymarketGeoblock.UNRECOGNIZED_RESPONSE.right(),
            expected = PredictionTradingPermission.UNKNOWN,
        ),
        PermissionModel(
            geoblock = PolymarketGeoblock.NO_RESPONSE.right(),
            expected = PredictionTradingPermission.UNKNOWN,
        ),
        PermissionModel(
            geoblock = PolymarketOnboardingError.Network.left(),
            expected = PredictionTradingPermission.UNKNOWN,
        ),
    )
}