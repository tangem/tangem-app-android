package com.tangem.features.kyc

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.KycSdkState
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.KycSdkStatus
import com.tangem.domain.tangempay.repository.TangemPayKycStore
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class KycSdkSessionTrackerTest {

    private val kycStore: TangemPayKycStore = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)

    private val userWalletId = UserWalletId("011")

    @BeforeEach
    fun resetMocks() {
        clearMocks(kycStore, analytics)
    }

    @Test
    fun `GIVEN sdk state WHEN onStateChanged THEN state saved to store`() = runTest {
        // Arrange
        val tracker = createTracker()

        // Act
        tracker.onStateChanged(userWalletId, KycSdkState.PENDING)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { kycStore.saveSdkState(userWalletId, KycSdkState.PENDING) }
    }

    @Test
    fun `GIVEN two quick state changes WHEN saved THEN latest state written last and stale one never`() = runTest {
        // Arrange
        val tracker = createTracker()
        val savedStates = mutableListOf<KycSdkState>()
        coEvery { kycStore.saveSdkState(userWalletId, capture(savedStates)) } returns Unit

        // Act
        tracker.onStateChanged(userWalletId, KycSdkState.INCOMPLETE)
        tracker.onStateChanged(userWalletId, KycSdkState.PENDING)
        advanceUntilIdle()

        // Assert
        assertThat(savedStates.last()).isEqualTo(KycSdkState.PENDING)
        assertThat(savedStates).doesNotContain(KycSdkState.INCOMPLETE)
    }

    @Test
    fun `GIVEN store fails WHEN onStateChanged THEN no exception thrown`() = runTest {
        // Arrange
        val tracker = createTracker()
        coEvery { kycStore.saveSdkState(any(), any()) } throws IllegalStateException("disk full")

        // Act
        tracker.onStateChanged(userWalletId, KycSdkState.APPROVED)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { kycStore.saveSdkState(userWalletId, KycSdkState.APPROVED) }
    }

    @Test
    fun `GIVEN sdk closed WHEN onClosed THEN sdk closed event sent with origin source and case`() = runTest {
        // Arrange
        val tracker = createTracker()
        val origin = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)

        // Act
        tracker.onClosed(origin, KycSdkStatus.TEMPORARILY_DECLINED)

        // Assert
        verify(exactly = 1) {
            analytics.send(
                TangemPayAnalyticsEvents.KycSdkClosed(
                    status = KycSdkStatus.TEMPORARILY_DECLINED,
                    source = KycSource.REJECTED_SHEET,
                    kycCase = KycCase.DECLINED,
                ),
            )
        }
    }

    private fun TestScope.createTracker() = KycSdkSessionTracker(
        appScope = TestAppCoroutineScope(this),
        kycStore = kycStore,
        analytics = analytics,
    )
}