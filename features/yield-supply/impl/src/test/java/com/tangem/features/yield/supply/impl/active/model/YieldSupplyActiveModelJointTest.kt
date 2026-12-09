package com.tangem.features.yield.supply.impl.active.model

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.network.Network
import com.tangem.domain.yield.supply.models.YieldBoostStatus
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldSupplyActiveModelJointTest : YieldSupplyActiveModelTestBase() {

    @BeforeEach
    fun setUp() {
        every { network.derivationPath } returns Network.DerivationPath.Joint(value = "m/44'/60'/888888'/0/0")
        coEvery { getYieldBoostStatusUseCase(any(), any()) } returns YieldBoostStatus.NotStarted.right()
        every { claimTracker.isClaimInFlight(any(), any()) } returns flowOf(false)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a joint account token WHEN a single signer action is tapped THEN its sheet stays closed`(
        action: SingleSignerAction,
    ) = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        val slot = FakeSlotHost(model.slotNavigation)
        advanceUntilIdle()

        // Act
        action.tap(model)
        advanceUntilIdle()

        // Assert
        assertThat(slot.configuration).isNull()

        model.onDestroy()
    }

    @Test
    fun `GIVEN a joint account token WHEN stop earning is tapped THEN the request sheet opens with no claim offer`() =
        runTest {
            // Arrange
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            val slot = FakeSlotHost(model.slotNavigation)
            advanceUntilIdle()

            // Act
            model.onStopEarning()
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isEqualTo(YieldSupplyActiveRoute.Exit)

            model.onDestroy()
        }

    private fun provideTestModels() = listOf(
        SingleSignerAction(name = "approve") { it.onApprove() },
        SingleSignerAction(name = "claim rewards") { it.onClaimRewardsClick(chainId = 1, userAddress = "0xsafe") },
    )

    class SingleSignerAction(private val name: String, val tap: (YieldSupplyActiveModel) -> Unit) {
        override fun toString(): String = name
    }
}