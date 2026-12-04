package com.tangem.features.kyc

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.error.UniversalError
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.KycStartInfo
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.KycSdkOpenFailReason
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.domain.tangempay.repository.KycRepository
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultKycModelTest {

    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val kycRepository: KycRepository = mockk()
    private val tangemPayEligibilityManager: TangemPayEligibilityManager = mockk(relaxed = true)
    private val networkConnectionManager: NetworkConnectionManager = mockk()

    private val userWalletId = UserWalletId("011")
    private val startInfo = KycStartInfo(token = "token", locale = "en")
    private val tokenError = object : UniversalError {
        override val errorCode: Int = 110001
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(analytics, kycRepository, tangemPayEligibilityManager, networkConnectionManager)
        every { networkConnectionManager.isOnlineSync } returns true
    }

    @ParameterizedTest
    @MethodSource("provideOrigins")
    fun `GIVEN origin WHEN model created THEN flow opened event sent with its source and case`(
        origin: KycOrigin,
    ) = runTest {
        // Arrange
        coEvery { kycRepository.getKycStartInfo(userWalletId) } returns startInfo.right()

        // Act
        val model = createModel(origin = origin)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analytics.send(TangemPayAnalyticsEvents.KycFlowOpened(source = origin.source, kycCase = origin.kycCase))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN start info loaded WHEN model created THEN state emitted and no open failed event sent`() = runTest {
        // Arrange
        coEvery { kycRepository.getKycStartInfo(userWalletId) } returns startInfo.right()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isEqualTo(startInfo)
        verify(exactly = 1) { tangemPayEligibilityManager.reset() }
        verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents.KycSdkOpenFailed>()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN start info request fails WHEN model created THEN open failed event sent with reason`(
        model: OpenFailedModel,
    ) = runTest {
        // Arrange
        coEvery { kycRepository.getKycStartInfo(userWalletId) } returns tokenError.left()
        every { networkConnectionManager.isOnlineSync } returns model.isOnline

        // Act
        val kycModel = createModel(origin = REJECTED_SHEET_ORIGIN)
        advanceUntilIdle()

        // Assert
        val expectedEvent = TangemPayAnalyticsEvents.KycSdkOpenFailed(
            reason = model.expectedReason,
            source = KycSource.REJECTED_SHEET,
            kycCase = KycCase.DECLINED,
        )
        assertThat(kycModel.uiState.value).isNull()
        verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.KycSdkOpenFailed>()) }
        verify(exactly = 1) { analytics.send(expectedEvent) }
        verify(exactly = 0) { tangemPayEligibilityManager.reset() }
        kycModel.onDestroy()
    }

    @Test
    fun `GIVEN start info loading WHEN model destroyed THEN no open failed event sent`() = runTest {
        // Arrange
        coEvery { kycRepository.getKycStartInfo(userWalletId) } coAnswers { awaitCancellation() }
        val model = createModel()
        runCurrent()

        // Act
        model.onDestroy()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents.KycSdkOpenFailed>()) }
    }

    private fun provideTestModels() = listOf(
        OpenFailedModel(isOnline = true, expectedReason = KycSdkOpenFailReason.TOKEN_FAILED),
        OpenFailedModel(isOnline = false, expectedReason = KycSdkOpenFailReason.NETWORK),
    )

    private fun provideOrigins() = listOf(
        KycOrigin(source = KycSource.ONBOARDING, kycCase = null),
        KycOrigin(source = KycSource.ADDITIONAL_INFO, kycCase = null),
        KycOrigin(source = KycSource.IN_PROGRESS_SHEET, kycCase = KycCase.ON_REVIEW),
        REJECTED_SHEET_ORIGIN,
    )

    private fun TestScope.createModel(origin: KycOrigin = ONBOARDING_ORIGIN) = DefaultKycModel(
        paramsContainer = MutableParamsContainer(KycComponent.Params(userWalletId = userWalletId, origin = origin)),
        analytics = analytics,
        dispatchers = createTestingCoroutineDispatcherProvider(),
        kycRepository = kycRepository,
        tangemPayEligibilityManager = tangemPayEligibilityManager,
        networkConnectionManager = networkConnectionManager,
    )

    data class OpenFailedModel(val isOnline: Boolean, val expectedReason: KycSdkOpenFailReason)

    private companion object {
        val ONBOARDING_ORIGIN = KycOrigin(source = KycSource.ONBOARDING, kycCase = null)
        val REJECTED_SHEET_ORIGIN = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)
    }
}