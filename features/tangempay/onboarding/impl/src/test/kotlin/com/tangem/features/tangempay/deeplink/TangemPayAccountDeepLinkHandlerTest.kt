package com.tangem.features.tangempay.deeplink

import android.net.Uri
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.tangempay.TangemPayDetailsInitialRoute
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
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
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayAccountDeepLinkHandlerTest {

    private val router: Router = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk(relaxed = true)
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk()

    @BeforeEach
    fun setUp() {
        clearMocks(router, userWalletsListRepository, paymentAccountStatusFetcher, paymentAccountStatusSupplier)
        mockkObject(TangemLogger)
        every { TangemLogger.i(any()) } just Runs
        every { router.popTo(any<FeatureEntry>(), any()) } answers { secondArg<(Boolean) -> Unit>().invoke(true) }
        coEvery { userWalletsListRepository.selectedUserWalletSync() } returns unlockedWallet()
        every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns flowOf(paymentStatus())
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(TangemLogger)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ScreenResolution {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN screen query param WHEN deeplink handled THEN details open on the requested screen`(
            model: ScreenModel,
        ) = runTest {
            // Arrange
            val status = paymentStatus()
            every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns flowOf(status)

            // Act
            handle(scope = this, queryParams = model.queryParams)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(
                    route = TangemPayDetailsFeatureEntry(status = status, initialRoute = model.expectedRoute),
                    onComplete = any(),
                )
            }
        }

        private fun provideTestModels() = listOf(
            ScreenModel(queryParams = emptyMap(), expectedRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS),
            ScreenModel(screen = "add_funds", expectedRoute = TangemPayDetailsInitialRoute.ADD_FUNDS),
            ScreenModel(screen = "va_onramp", expectedRoute = TangemPayDetailsInitialRoute.VA_ONRAMP),
            ScreenModel(screen = "va_onramp_details", expectedRoute = TangemPayDetailsInitialRoute.VA_ONRAMP_DETAILS),
            ScreenModel(screen = "select_plan", expectedRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS),
            ScreenModel(screen = "current_plan", expectedRoute = TangemPayDetailsInitialRoute.CURRENT_PLAN),
            ScreenModel(screen = "change_plan", expectedRoute = TangemPayDetailsInitialRoute.CHANGE_PLAN),
            ScreenModel(screen = "cashback", expectedRoute = TangemPayDetailsInitialRoute.CASHBACK),
            ScreenModel(screen = "order_card", expectedRoute = TangemPayDetailsInitialRoute.ORDER_CARD),
            ScreenModel(screen = "CASHBACK", expectedRoute = TangemPayDetailsInitialRoute.CASHBACK),
            ScreenModel(screen = "unknown", expectedRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS),
            ScreenModel(screen = " ", expectedRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS),
        )
    }

    @Nested
    inner class SelectPlan {

        @Test
        fun `GIVEN verified status WHEN select plan deeplink handled THEN verified screen opens`() = runTest {
            // Arrange
            val status = paymentStatus(PaymentAccountStatusValue.Verified(source = StatusSource.ACTUAL))
            every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns flowOf(status)

            // Act
            handle(scope = this, queryParams = mapOf("screen" to "select_plan"))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(route = TangemPayOnboardingFeatureEntry.TangemPayVerified(userWalletId = USER_WALLET_ID), onComplete = any())
            }
            verify(exactly = 0) { router.push(any<TangemPayDetailsFeatureEntry>(), any()) }
        }

        @Test
        fun `GIVEN verified status WHEN another screen deeplink handled THEN nothing opens`() = runTest {
            // Arrange
            val status = paymentStatus(PaymentAccountStatusValue.Verified(source = StatusSource.ACTUAL))
            every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns flowOf(status)

            // Act
            handle(scope = this, queryParams = mapOf("screen" to "add_funds"))
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(any(), any()) }
            verify(exactly = 1) { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccountGating {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN payment account status WHEN deeplink handled THEN details open only for openable statuses`(
            model: StatusModel,
        ) = runTest {
            // Arrange
            every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns flowOf(paymentStatus(model.value))

            // Act
            handle(scope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = if (model.isOpenable) 1 else 0) {
                router.push(any<TangemPayDetailsFeatureEntry>(), any())
            }
            verify(atLeast = 1) { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
        }

        @Test
        fun `GIVEN no selected wallet WHEN deeplink handled THEN wallet screen opens and details do not`() = runTest {
            // Arrange
            coEvery { userWalletsListRepository.selectedUserWalletSync() } returns null

            // Act
            handle(scope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
            verify(exactly = 0) { router.push(any<TangemPayDetailsFeatureEntry>(), any()) }
        }

        @Test
        fun `GIVEN locked selected wallet WHEN deeplink handled THEN details do not open`() = runTest {
            // Arrange
            coEvery { userWalletsListRepository.selectedUserWalletSync() } returns lockedWallet()

            // Act
            handle(scope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(any<TangemPayDetailsFeatureEntry>(), any()) }
        }

        @Test
        fun `GIVEN status is never emitted WHEN deeplink handled THEN details do not open`() = runTest {
            // Arrange
            every { paymentAccountStatusSupplier.invoke(any<UserWalletId>()) } returns emptyFlow()

            // Act
            handle(scope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(any<TangemPayDetailsFeatureEntry>(), any()) }
        }

        private fun provideTestModels() = listOf(
            StatusModel(PaymentAccountStatusValue.Empty, isOpenable = false),
            StatusModel(PaymentAccountStatusValue.NotCreated, isOpenable = false),
            StatusModel(PaymentAccountStatusValue.Error.Unavailable, isOpenable = false),
            StatusModel(PaymentAccountStatusValue.Error.NotSynced, isOpenable = false),
            StatusModel(PaymentAccountStatusValue.Error.ExposedDevice, isOpenable = false),
            StatusModel(PaymentAccountStatusValue.Error.CardIssueFailed("customer-id"), isOpenable = false),
            StatusModel(mockk<PaymentAccountStatusValue.UnderReview>(relaxed = true), isOpenable = false),
            StatusModel(PaymentAccountStatusValue.Verified(source = StatusSource.ACTUAL), isOpenable = false),
            StatusModel(PaymentAccountStatusValue.Loading, isOpenable = true),
            StatusModel(mockk<PaymentAccountStatusValue.Loaded>(relaxed = true), isOpenable = true),
            StatusModel(mockk<PaymentAccountStatusValue.Deactivated>(relaxed = true), isOpenable = true),
        )
    }

    private fun handle(scope: TestScope, queryParams: Map<String, String> = emptyMap()) =
        TangemPayAccountDeepLinkHandler(
            paymentAccountDeepLinkResolver = PaymentAccountDeepLinkResolver(
                userWalletsListRepository = userWalletsListRepository,
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
                paymentAccountStatusSupplier = paymentAccountStatusSupplier,
            ),
        ).handle(
            DeepLinkRequest(
                uri = mockk<Uri>(),
                queryParams = queryParams,
                scope = scope,
                isFromOnNewIntent = false,
                router = router,
            ),
        )

    private fun unlockedWallet(id: UserWalletId = USER_WALLET_ID): UserWallet = mockk<UserWallet.Hot>(relaxed = true) {
        every { walletId } returns id
        every { isLocked } returns false
    }

    private fun lockedWallet(id: UserWalletId = USER_WALLET_ID): UserWallet = mockk<UserWallet.Hot>(relaxed = true) {
        every { walletId } returns id
        every { isLocked } returns true
    }

    private fun paymentStatus(value: PaymentAccountStatusValue = loadedValue()): AccountStatus.Payment =
        mockk(relaxed = true) {
            every { this@mockk.value } returns value
        }

    private fun loadedValue(statusSource: StatusSource = StatusSource.ACTUAL): PaymentAccountStatusValue.Loaded =
        mockk(relaxed = true) {
            every { source } returns statusSource
        }

    internal data class ScreenModel(
        val queryParams: Map<String, String>,
        val expectedRoute: TangemPayDetailsInitialRoute,
    ) {
        constructor(screen: String, expectedRoute: TangemPayDetailsInitialRoute) : this(
            queryParams = mapOf("screen" to screen),
            expectedRoute = expectedRoute,
        )

        override fun toString(): String = "${queryParams["screen"] ?: "no screen"} -> $expectedRoute"
    }

    internal data class StatusModel(val value: PaymentAccountStatusValue, val isOpenable: Boolean) {
        override fun toString(): String = "${value::class.simpleName} -> $isOpenable"
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}