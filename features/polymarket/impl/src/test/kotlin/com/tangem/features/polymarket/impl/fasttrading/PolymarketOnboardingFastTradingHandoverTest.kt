package com.tangem.features.polymarket.impl.fasttrading

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketOnboardingFastTrading
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStart
import com.tangem.domain.polymarket.usecase.StartPolymarketSessionKeyOperationUseCase
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class PolymarketOnboardingFastTradingHandoverTest {

    private val startSessionKeyOperation: StartPolymarketSessionKeyOperationUseCase = mockk()

    private val handover = PolymarketOnboardingFastTradingHandover(startSessionKeyOperation)

    @BeforeEach
    fun resetMocks() {
        clearMocks(startSessionKeyOperation)
    }

    @Test
    fun `GIVEN a signed authorization WHEN accepted THEN it is sent and no failure is kept`() = runTest {
        // Arrange
        every { startSessionKeyOperation(USER_WALLET_ID, SEND_SIGNED) } returns
            PolymarketSessionKeyOperationStart.Started(id = 1)

        // Act
        handover.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.Signed(AUTHORIZATION))

        // Assert
        verify(exactly = 1) { startSessionKeyOperation(USER_WALLET_ID, SEND_SIGNED) }
        assertThat(handover.observeFailure(USER_WALLET_ID).first()).isFalse()
    }

    @Test
    fun `GIVEN another operation is running WHEN a signed authorization is accepted THEN a failure is kept`() =
        runTest {
            // Arrange
            every { startSessionKeyOperation(USER_WALLET_ID, SEND_SIGNED) } returns
                PolymarketSessionKeyOperationStart.Busy

            // Act
            handover.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.Signed(AUTHORIZATION))

            // Assert
            assertThat(handover.observeFailure(USER_WALLET_ID).first()).isTrue()
        }

    @Test
    fun `GIVEN fast trading asked for but not enabled WHEN accepted THEN a failure is kept and nothing is sent`() =
        runTest {
            // Act
            handover.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)

            // Assert
            assertThat(handover.observeFailure(USER_WALLET_ID).first()).isTrue()
            assertThat(handover.observeFailure(OTHER_WALLET_ID).first()).isFalse()
            verify(exactly = 0) { startSessionKeyOperation(any(), any()) }
        }

    @Test
    fun `GIVEN fast trading not asked for WHEN accepted THEN nothing is sent and no failure is kept`() = runTest {
        // Act
        handover.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotRequested)

        // Assert
        assertThat(handover.observeFailure(USER_WALLET_ID).first()).isFalse()
        verify(exactly = 0) { startSessionKeyOperation(any(), any()) }
    }

    @Test
    fun `GIVEN a kept failure WHEN it is acknowledged THEN it is reported once`() = runTest {
        handover.observeFailure(USER_WALLET_ID).test {
            // Arrange
            assertThat(awaitItem()).isFalse()

            // Act
            handover.reportFailure(USER_WALLET_ID)
            val reported = awaitItem()
            handover.acknowledgeFailure(USER_WALLET_ID)
            val acknowledged = awaitItem()

            // Assert
            assertThat(reported).isTrue()
            assertThat(acknowledged).isFalse()
            expectNoEvents()
        }
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val OTHER_WALLET_ID = UserWalletId("022")
        val AUTHORIZATION = PolymarketSessionKeyAuthorization(
            ownerAddress = "0x1111111111111111111111111111111111111111",
            depositWalletAddress = "0x2222222222222222222222222222222222222222",
            sessionKeyAddress = "0x5e55000000000000000000000000000000000001",
            deviceId = "device",
            deviceName = "Pixel",
            validUntil = "1804982000",
            nonce = "1",
            deadline = "1789431140",
            call = PolymarketApprovalCall(target = "0x2222222222222222222222222222222222222222", value = "0", data = "0x"),
            signature = "0xfeedbeef",
        )
        val SEND_SIGNED = PolymarketSessionKeyOperationRequest.ActivateSigned(AUTHORIZATION)
    }
}