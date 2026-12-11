package com.tangem.features.tangempay.eligibility.country

import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.tangempay.TangemPayCountry
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.tangempay.TangemPayRegion
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.ClearTangemPayCustomerResidencyUseCase
import com.tangem.domain.tangempay.usecase.GetTangemPayCountriesUseCase
import com.tangem.domain.tangempay.usecase.GetTangemPayProductsAvailabilityForCountryUseCase
import com.tangem.domain.tangempay.usecase.GetTangemPayRegionsUseCase
import com.tangem.domain.tangempay.usecase.StoreTangemPayCustomerResidencyUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.tangempay.eligibility.EligibilityInnerRoute
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ResidencyListModelTest {

    private val router: Router = mockk(relaxed = true)
    private val getCountriesUseCase: GetTangemPayCountriesUseCase = mockk()
    private val getRegionsUseCase: GetTangemPayRegionsUseCase = mockk()
    private val getProductsAvailabilityUseCase: GetTangemPayProductsAvailabilityForCountryUseCase = mockk()
    private val storeCustomerResidencyUseCase: StoreTangemPayCustomerResidencyUseCase = mockk()
    private val clearCustomerResidencyUseCase: ClearTangemPayCustomerResidencyUseCase = mockk()
    private val onboardingRepository: OnboardingRepository = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            router,
            getCountriesUseCase,
            getRegionsUseCase,
            getProductsAvailabilityUseCase,
            storeCustomerResidencyUseCase,
            clearCustomerResidencyUseCase,
            onboardingRepository,
            uiMessageSender,
            analytics,
        )
        coEvery { getCountriesUseCase() } returns listOf(GERMANY, USA).right()
        coEvery { getProductsAvailabilityUseCase(GERMANY.code, null) } returns
            setOf(TangemPayProduct.PAYMENT_ACCOUNT).right()
        coEvery { storeCustomerResidencyUseCase(any(), any()) } just Runs
        coEvery { clearCustomerResidencyUseCase(any()) } just Runs
    }

    @Test
    fun `GIVEN eligible country WHEN country clicked THEN customer residency cleared`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns
            customerInfo(KycStatus.APPROVED).right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.item(GERMANY.code).onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { clearCustomerResidencyUseCase(USER_WALLET_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no products available in region WHEN region clicked THEN residency stored`() = runTest {
        // Arrange
        coEvery { getRegionsUseCase(USA.code) } returns listOf(TEXAS).right()
        coEvery { getProductsAvailabilityUseCase(USA.code, TEXAS.code) } returns emptySet<TangemPayProduct>().right()
        val regionsModel = createModel(
            testScope = this,
            step = ResidencyListComponent.Step.Regions(countryCode = USA.code, countryName = USA.name),
        )
        advanceUntilIdle()

        // Act
        regionsModel.item(TEXAS.code).onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            storeCustomerResidencyUseCase(
                userWalletId = USER_WALLET_ID,
                residency = TangemPayCustomerResidency(countryCode = USA.code, regionCode = TEXAS.code),
            )
        }
        verify(exactly = 1) {
            router.push(
                route = EligibilityInnerRoute.RegionUnavailable(countryCode = USA.code, regionCode = TEXAS.code),
                onComplete = any(),
            )
        }
        regionsModel.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN eligible country WHEN country clicked THEN next screen opened by KYC status`(
        model: ContinueModel,
    ) = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns
            customerInfo(model.kycStatus).right()
        coEvery { getProductsAvailabilityUseCase(GERMANY.code, null) } returns model.availableProducts.right()
        val residencyModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        residencyModel.item(GERMANY.code).onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.replaceAll(routes = model.expectedRoutes.toTypedArray(), onComplete = any()) }
        residencyModel.onDestroy()
    }

    @Test
    fun `GIVEN Sell residency WHEN KYC is pending THEN only the residency route is replaced`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns
            customerInfo(KycStatus.PENDING).right()
        coEvery { getProductsAvailabilityUseCase(GERMANY.code, null) } returns
            setOf(TangemPayProduct.BANKING_ACCOUNT).right()
        val model = createModel(testScope = this, shouldPreserveStackThroughKyc = true)
        advanceUntilIdle()

        // Act
        model.item(GERMANY.code).onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceCurrent(
                KycFeatureEntry(USER_WALLET_ID, KycOrigin(source = KycSource.ONBOARDING, kycCase = null)),
                any(),
            )
        }
        verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN Sell residency WHEN KYC is approved THEN approved activation replaces residency`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns
            customerInfo(KycStatus.APPROVED).right()
        coEvery { getProductsAvailabilityUseCase(GERMANY.code, null) } returns
            setOf(TangemPayProduct.BANKING_ACCOUNT).right()
        val model = createModel(testScope = this, shouldPreserveStackThroughKyc = true)
        advanceUntilIdle()

        // Act
        model.item(GERMANY.code).onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceCurrent(
                TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
                    TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.FromUsdAccountSell(
                        userWalletId = USER_WALLET_ID,
                        isResidencyApproved = true,
                    ),
                ),
                any(),
            )
        }
        verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN availability check fails WHEN country clicked THEN early filter retry event sent`() = runTest {
        // Arrange
        coEvery { getProductsAvailabilityUseCase(GERMANY.code, null) } returns TangemPayApiError.ServerUnavailable.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.item(GERMANY.code).onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analytics.send(
                TangemPayAnalyticsEvents.EligibilityRetryScreenOpened(
                    stage = TangemPayAnalyticsEvents.EligibilityStage.EARLY_FILTER,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN customer info request fails WHEN country clicked THEN error shown AND item loading released`() =
        runTest {
            // Arrange
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns
                TangemPayApiError.ServerUnavailable.left()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.item(GERMANY.code).onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { uiMessageSender.send(any()) }
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            assertThat(model.item(GERMANY.code).isLoading).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN country with regions WHEN country and region clicked THEN single eligibility result sent`() =
        runTest {
            // Arrange
            coEvery { getProductsAvailabilityUseCase(USA.code, null) } returns
                setOf(TangemPayProduct.BANKING_ACCOUNT).right()
            coEvery { getProductsAvailabilityUseCase(USA.code, TEXAS.code) } returns
                setOf(TangemPayProduct.BANKING_ACCOUNT).right()
            coEvery { getRegionsUseCase(USA.code) } returns listOf(TEXAS).right()
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns
                customerInfo(KycStatus.APPROVED).right()
            val countriesModel = createModel(testScope = this)
            val regionsModel = createModel(
                testScope = this,
                step = ResidencyListComponent.Step.Regions(countryCode = USA.code, countryName = USA.name),
            )
            advanceUntilIdle()

            // Act
            countriesModel.item(USA.code).onClick()
            advanceUntilIdle()
            regionsModel.item(TEXAS.code).onClick()
            advanceUntilIdle()

            // Assert
            val sentEvents = mutableListOf<AnalyticsEvent>()
            verify { analytics.send(capture(sentEvents)) }
            assertThat(sentEvents.filterIsInstance<TangemPayAnalyticsEvents.Eligibility.EligibilityCheckResult>())
                .containsExactly(
                    TangemPayAnalyticsEvents.Eligibility.EligibilityCheckResult(
                        availableProducts = setOf(TangemPayProduct.BANKING_ACCOUNT),
                        country = USA.name,
                        state = TEXAS.name,
                    ),
                )
            verify(exactly = 1) {
                router.push(
                    route = EligibilityInnerRoute.Regions(countryCode = USA.code, countryName = USA.name),
                    onComplete = any(),
                )
            }
            countriesModel.onDestroy()
            regionsModel.onDestroy()
        }

    private fun provideTestModels() = availableProductsCombinations().flatMap { availableProducts ->
        listOf(
            ContinueModel(
                availableProducts = availableProducts,
                kycStatus = KycStatus.APPROVED,
                expectedRoutes = listOf(WalletFeatureEntry),
            ),
            ContinueModel(
                availableProducts = availableProducts,
                kycStatus = KycStatus.PENDING,
                expectedRoutes = listOf(
                    WalletFeatureEntry,
                    KycFeatureEntry(
                        userWalletId = USER_WALLET_ID,
                        origin = KycOrigin(source = KycSource.ONBOARDING, kycCase = null),
                    ),
                ),
            ),
        )
    }

    private fun availableProductsCombinations(): List<Set<TangemPayProduct>> =
        TangemPayProduct.entries.map(::setOf) + listOf(TangemPayProduct.entries.toSet())

    private fun createModel(
        testScope: TestScope,
        step: ResidencyListComponent.Step = ResidencyListComponent.Step.Countries,
        shouldPreserveStackThroughKyc: Boolean = false,
    ) = ResidencyListModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        router = router,
        getCountriesUseCase = getCountriesUseCase,
        getRegionsUseCase = getRegionsUseCase,
        getProductsAvailabilityUseCase = getProductsAvailabilityUseCase,
        storeCustomerResidencyUseCase = storeCustomerResidencyUseCase,
        clearCustomerResidencyUseCase = clearCustomerResidencyUseCase,
        onboardingRepository = onboardingRepository,
        uiMessageSender = uiMessageSender,
        analytics = analytics,
        paramsContainer = MutableParamsContainer(
            value = ResidencyListComponent.Params(
                userWalletId = USER_WALLET_ID,
                step = step,
                onCloseClick = {},
                shouldPreserveStackThroughKyc = shouldPreserveStackThroughKyc,
            ),
        ),
    )

    private fun customerInfo(kycStatus: KycStatus): CustomerInfo = mockk {
        every { this@mockk.kycStatus } returns kycStatus
    }

    private fun ResidencyListModel.item(id: String): ResidencyListUM.ItemUM {
        val content = uiState.value.content as ResidencyListUM.Content.Sections
        return content.sections.flatMap { it.items }.first { it.id == id }
    }

    data class ContinueModel(
        val availableProducts: Set<TangemPayProduct>,
        val kycStatus: KycStatus,
        val expectedRoutes: List<FeatureEntry>,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val GERMANY = TangemPayCountry(
            code = "DE",
            name = "Germany",
            flagUrl = null,
            isSuggested = false,
            hasRegions = false,
        )
        val USA = TangemPayCountry(
            code = "US",
            name = "United States",
            flagUrl = null,
            isSuggested = false,
            hasRegions = true,
        )
        val TEXAS = TangemPayRegion(code = "TX", name = "Texas", isSuggested = false)
    }
}