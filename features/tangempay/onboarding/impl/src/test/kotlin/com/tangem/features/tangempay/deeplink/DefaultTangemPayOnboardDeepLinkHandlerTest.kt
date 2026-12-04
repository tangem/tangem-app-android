package com.tangem.features.tangempay.deeplink

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.logging.TangemLogger
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultTangemPayOnboardDeepLinkHandlerTest {

    private val router: Router = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk(relaxed = true)
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk()
    private val eligibilityManager: TangemPayEligibilityManager = mockk()

    private val pushedRoutes = mutableListOf<FeatureEntry>()
    private val poppedToRoutes = mutableListOf<FeatureEntry>()

    private val onboarding = TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
        mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.Deeplink(deeplink = LINK),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(
            router,
            userWalletsListRepository,
            paymentAccountStatusFetcher,
            paymentAccountStatusSupplier,
            eligibilityManager,
        )
        pushedRoutes.clear()
        poppedToRoutes.clear()
        mockkObject(TangemLogger)
        every { TangemLogger.i(any()) } just Runs
        every { router.push(capture(pushedRoutes), any()) } just Runs
        every { router.popTo(capture(poppedToRoutes), any()) } answers { secondArg<(Boolean) -> Unit>().invoke(true) }
        coEvery { userWalletsListRepository.selectedUserWalletSync() } returns wallet(isLocked = false)
        every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns
            flowOf(paymentStatus(PaymentAccountStatusValue.NotCreated))
        givenCompatibleWallets(compatible = listOf(SELECTED_WALLET_ID), offer = listOf(SELECTED_WALLET_ID))
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(TangemLogger)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SelectedWalletStatus {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN payment account status of the selected wallet WHEN link handled THEN expected screen opens`(
            model: StatusModel,
        ) = runTest {
            // Arrange
            every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns flowOf(model.status)

            // Act
            handle(scope = this)
            advanceUntilIdle()

            // Assert
            assertThat(poppedToRoutes).containsExactlyElementsIn(model.expectedPoppedTo)
            assertThat(pushedRoutes).containsExactlyElementsIn(model.expectedPushed)
        }

        private fun provideTestModels(): List<StatusModel> {
            val loading = paymentStatus(PaymentAccountStatusValue.Loading)
            val loaded = paymentStatus(mockk<PaymentAccountStatusValue.Loaded>(relaxed = true))
            val deactivated = paymentStatus(mockk<PaymentAccountStatusValue.Deactivated>(relaxed = true))

            return listOf(
                StatusModel.accountOpened(loading),
                StatusModel.accountOpened(loaded),
                StatusModel.accountOpened(deactivated),
                StatusModel(
                    status = paymentStatus(PaymentAccountStatusValue.Verified(source = StatusSource.ACTUAL)),
                    expectedPoppedTo = listOf(WalletFeatureEntry),
                    expectedPushed = listOf(
                        TangemPayOnboardingFeatureEntry.TangemPayVerified(userWalletId = SELECTED_WALLET_ID),
                    ),
                ),
                StatusModel.walletOpened(
                    PaymentAccountStatusValue.KycRequired(
                        source = StatusSource.ACTUAL,
                        customerId = null,
                        customerResidency = null,
                    ),
                ),
                StatusModel.walletOpened(mockk<PaymentAccountStatusValue.UnderReview>(relaxed = true)),
                StatusModel.walletOpened(PaymentAccountStatusValue.Error.CardIssueFailed(customerId = "customer-id")),
                StatusModel.walletOpened(PaymentAccountStatusValue.Error.Unavailable),
                StatusModel.walletOpened(PaymentAccountStatusValue.Error.NotSynced),
                StatusModel.walletOpened(PaymentAccountStatusValue.Error.ExposedDevice),
                StatusModel(
                    status = paymentStatus(PaymentAccountStatusValue.NotCreated),
                    expectedPoppedTo = emptyList(),
                    expectedPushed = listOf(onboarding),
                ),
                StatusModel(
                    status = paymentStatus(PaymentAccountStatusValue.Empty),
                    expectedPoppedTo = emptyList(),
                    expectedPushed = listOf(onboarding),
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NoAccountInSelectedWallet {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN other wallets WHEN link handled THEN onboarding opens unless one has Tangem Pay`(
            model: OtherWalletsModel,
        ) = runTest {
            // Arrange
            givenCompatibleWallets(compatible = model.compatible, offer = model.offer)

            // Act
            handle(scope = this)
            advanceUntilIdle()

            // Assert
            assertThat(poppedToRoutes).containsExactlyElementsIn(model.expectedPoppedTo)
            assertThat(pushedRoutes).containsExactlyElementsIn(model.expectedPushed)
        }

        @Test
        fun `GIVEN status is never emitted WHEN link handled THEN onboarding opens`() = runTest {
            // Arrange
            every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns emptyFlow()

            // Act
            handle(scope = this)
            advanceUntilIdle()

            // Assert
            assertThat(poppedToRoutes).isEmpty()
            assertThat(pushedRoutes).containsExactly(onboarding)
        }

        private fun provideTestModels() = listOf(
            OtherWalletsModel(
                description = "another wallet is a customer",
                compatible = listOf(SELECTED_WALLET_ID, OTHER_WALLET_ID),
                offer = listOf(SELECTED_WALLET_ID),
                expectedPoppedTo = listOf(WalletFeatureEntry),
                expectedPushed = emptyList(),
            ),
            OtherWalletsModel(
                description = "no wallet is a customer",
                compatible = listOf(SELECTED_WALLET_ID, OTHER_WALLET_ID),
                offer = listOf(SELECTED_WALLET_ID, OTHER_WALLET_ID),
                expectedPoppedTo = emptyList(),
                expectedPushed = listOf(onboarding),
            ),
            OtherWalletsModel(
                description = "only the selected wallet is listed as a customer",
                compatible = listOf(SELECTED_WALLET_ID),
                offer = emptyList(),
                expectedPoppedTo = emptyList(),
                expectedPushed = listOf(onboarding),
            ),
            OtherWalletsModel(
                description = "no compatible wallets",
                compatible = emptyList(),
                offer = emptyList(),
                expectedPoppedTo = emptyList(),
                expectedPushed = listOf(onboarding),
            ),
        )
    }

    @Nested
    inner class NoUnlockedSelectedWallet {

        @Test
        fun `GIVEN no selected wallet WHEN link handled THEN onboarding opens without loading the account`() =
            runTest {
                // Arrange
                coEvery { userWalletsListRepository.selectedUserWalletSync() } returns null

                // Act
                handle(scope = this)
                advanceUntilIdle()

                // Assert
                assertThat(pushedRoutes).containsExactly(onboarding)
                coVerify(exactly = 0) { paymentAccountStatusFetcher.invoke(any<UserWalletId>()) }
            }

        @Test
        fun `GIVEN locked selected wallet WHEN link handled THEN onboarding opens without loading the account`() =
            runTest {
                // Arrange
                coEvery { userWalletsListRepository.selectedUserWalletSync() } returns wallet(isLocked = true)

                // Act
                handle(scope = this)
                advanceUntilIdle()

                // Assert
                assertThat(pushedRoutes).containsExactly(onboarding)
                coVerify(exactly = 0) { paymentAccountStatusFetcher.invoke(any<UserWalletId>()) }
            }
    }

    private fun handle(scope: TestScope) = DefaultTangemPayOnboardDeepLinkHandler(
        paymentAccountDeepLinkResolver = PaymentAccountDeepLinkResolver(
            userWalletsListRepository = userWalletsListRepository,
            paymentAccountStatusFetcher = paymentAccountStatusFetcher,
            paymentAccountStatusSupplier = paymentAccountStatusSupplier,
        ),
        eligibilityManager = eligibilityManager,
    ).handle(
        DeepLinkRequest(
            uri = mockk<Uri> { every { this@mockk.toString() } returns LINK },
            queryParams = mapOf("entry" to "banner", "id" to "campaign"),
            scope = scope,
            isFromOnNewIntent = false,
            router = router,
        ),
    )

    private fun givenCompatibleWallets(compatible: List<UserWalletId>, offer: List<UserWalletId>) {
        coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns compatible
        coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true) } returns offer
    }

    private fun wallet(isLocked: Boolean): UserWallet = mockk<UserWallet.Hot>(relaxed = true) {
        every { walletId } returns SELECTED_WALLET_ID
        every { this@mockk.isLocked } returns isLocked
    }

    internal data class StatusModel(
        val status: AccountStatus.Payment,
        val expectedPoppedTo: List<FeatureEntry>,
        val expectedPushed: List<FeatureEntry>,
    ) {
        override fun toString(): String = status.value::class.simpleName.orEmpty()

        companion object {
            fun accountOpened(status: AccountStatus.Payment) = StatusModel(
                status = status,
                expectedPoppedTo = listOf(WalletFeatureEntry),
                expectedPushed = listOf(TangemPayDetailsFeatureEntry(status = status)),
            )

            fun walletOpened(value: PaymentAccountStatusValue) = StatusModel(
                status = paymentStatus(value),
                expectedPoppedTo = listOf(WalletFeatureEntry),
                expectedPushed = emptyList(),
            )
        }
    }

    internal data class OtherWalletsModel(
        val description: String,
        val compatible: List<UserWalletId>,
        val offer: List<UserWalletId>,
        val expectedPoppedTo: List<FeatureEntry>,
        val expectedPushed: List<FeatureEntry>,
    ) {
        override fun toString(): String = description
    }

    private companion object {
        const val LINK = "tangem://onboard-visa?entry=banner&id=campaign"
        val SELECTED_WALLET_ID = UserWalletId("011")
        val OTHER_WALLET_ID = UserWalletId("022")

        fun paymentStatus(value: PaymentAccountStatusValue): AccountStatus.Payment = mockk(relaxed = true) {
            every { this@mockk.value } returns value
        }
    }
}