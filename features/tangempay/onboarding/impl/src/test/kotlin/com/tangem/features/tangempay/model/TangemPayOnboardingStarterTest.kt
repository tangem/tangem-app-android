@file:OptIn(ExperimentalCoroutinesApi::class)

package com.tangem.features.tangempay.model

import com.tangem.features.tangempay.model.TangemPayOnboardingStarter.BackStack
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.hotwallet.IsHotWalletCreationSupported
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.Offer
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.GetCustomerOffersUseCase
import com.tangem.domain.tangempay.usecase.ProduceTangemPayInitialDataUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.wallets.analytics.Settings.NoticeMobileWalletLimit
import com.tangem.domain.wallets.models.CreateHotWalletError
import com.tangem.domain.wallets.usecase.CreateHotWalletUseCase
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.Currency

internal class TangemPayOnboardingStarterTest {

    private val router: Router = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val repository: OnboardingRepository = mockk(relaxed = true)
    private val produceInitialDataUseCase: ProduceTangemPayInitialDataUseCase = mockk()
    private val getCustomerOffersUseCase: GetCustomerOffersUseCase = mockk()
    private val createHotWalletUseCase: CreateHotWalletUseCase = mockk()
    private val isHotWalletCreationSupported: IsHotWalletCreationSupported = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val loadingChanges = mutableListOf<Boolean>()
    private var exitCount = 0
    private var requestedWalletsIds: List<UserWalletId>? = null
    private val approvedCustomers = mutableListOf<UserWalletId>()

    private val callbacks = TangemPayOnboardingStarter.Callbacks(
        onLoadingChange = { isLoading -> loadingChanges += isLoading },
        onExit = { exitCount++ },
        onWalletSelectorRequested = { walletsIds -> requestedWalletsIds = walletsIds },
        onCustomerAlreadyApproved = { userWalletId -> approvedCustomers += userWalletId },
    )

    private val callbacksWithoutApprovedHandler = TangemPayOnboardingStarter.Callbacks(
        onLoadingChange = { isLoading -> loadingChanges += isLoading },
        onExit = { exitCount++ },
    )

    private val starter = TangemPayOnboardingStarter(
        router = router,
        uiMessageSender = uiMessageSender,
        repository = repository,
        produceInitialDataUseCase = produceInitialDataUseCase,
        getCustomerOffersUseCase = getCustomerOffersUseCase,
        createHotWalletUseCase = createHotWalletUseCase,
        isHotWalletCreationSupported = isHotWalletCreationSupported,
        analyticsEventHandler = analyticsEventHandler,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            router,
            uiMessageSender,
            repository,
            produceInitialDataUseCase,
            getCustomerOffersUseCase,
            createHotWalletUseCase,
            isHotWalletCreationSupported,
            analyticsEventHandler,
        )
        loadingChanges.clear()
        exitCount = 0
        requestedWalletsIds = null
        approvedCustomers.clear()
        coEvery { produceInitialDataUseCase(USER_WALLET_ID) } returns Unit.right()
        coEvery { repository.getCustomerInfo(USER_WALLET_ID) } returns customerInfo(KycStatus.PENDING).right()
    }

    @Nested
    inner class CampaignOrder {

        @Test
        fun `GIVEN outcome unknown WHEN startOnboarding is repeated THEN the same idempotency key is reused`() =
            runTest {
                // Arrange
                val idempotencyKeys = mutableListOf<String>()
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY)
                } returns campaignOffer().right()
                coEvery {
                    repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, capture(idempotencyKeys))
                } returns TangemPayApiError.ServerUnavailable.left()
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                assertThat(idempotencyKeys).hasSize(2)
                assertThat(idempotencyKeys.toSet()).hasSize(1)
            }

        @Test
        fun `GIVEN a definitive error WHEN startOnboarding is repeated THEN a new idempotency key is used`() =
            runTest {
                // Arrange
                val idempotencyKeys = mutableListOf<String>()
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY)
                } returns campaignOffer().right()
                coEvery {
                    repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, capture(idempotencyKeys))
                } returns TangemPayApiError.CardIssueActiveOrderExists.left()
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                assertThat(idempotencyKeys).hasSize(2)
                assertThat(idempotencyKeys.toSet()).hasSize(2)
            }

        @Test
        fun `GIVEN the order was created WHEN startOnboarding runs again THEN a new idempotency key is used`() =
            runTest {
                // Arrange
                val idempotencyKeys = mutableListOf<String>()
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY)
                } returns campaignOffer().right()
                coEvery {
                    repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, capture(idempotencyKeys))
                } returns ORDER_ID.right()
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                assertThat(idempotencyKeys).hasSize(2)
                assertThat(idempotencyKeys.toSet()).hasSize(2)
            }

        @Test
        fun `GIVEN outcome unknown WHEN the campaign offer changes THEN a new idempotency key is used`() =
            runTest {
                // Arrange
                val idempotencyKeys = mutableListOf<String>()
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY)
                } returnsMany listOf(campaignOffer().right(), campaignOffer(OTHER_SPECIFICATION_NAME).right())
                coEvery {
                    repository.createOrder(USER_WALLET_ID, any(), capture(idempotencyKeys))
                } returns TangemPayApiError.ServerUnavailable.left()
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                assertThat(idempotencyKeys).hasSize(2)
                assertThat(idempotencyKeys.toSet()).hasSize(2)
            }

        @Test
        fun `GIVEN outcome unknown on two wallets WHEN the first wallet retries THEN its own key is reused`() =
            runTest {
                // Arrange
                val idempotencyKeys = mutableListOf<String>()
                coEvery { produceInitialDataUseCase(OTHER_USER_WALLET_ID) } returns Unit.right()
                coEvery {
                    repository.getCustomerInfo(OTHER_USER_WALLET_ID)
                } returns customerInfo(KycStatus.PENDING).right()
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(any(), CAMPAIGN_KEY)
                } returns campaignOffer().right()
                coEvery {
                    repository.createOrder(any(), CAMPAIGN_REQUEST, capture(idempotencyKeys))
                } returns TangemPayApiError.ServerUnavailable.left()
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)
                starter.startOnboarding(OTHER_USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                assertThat(idempotencyKeys).hasSize(3)
                assertThat(idempotencyKeys[1]).isNotEqualTo(idempotencyKeys[0])
                assertThat(idempotencyKeys[2]).isEqualTo(idempotencyKeys[0])
            }

        @Test
        fun `GIVEN no campaign offer WHEN startOnboarding THEN dialog shown AND no order AND KYC not opened`() =
            runTest {
                // Arrange
                coEvery { getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY) } returns null.right()

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                verify(exactly = 1) { uiMessageSender.send(any<DialogMessage>()) }
                coVerify(exactly = 0) { repository.createOrder(any(), any(), any()) }
                verify(exactly = 0) { router.replaceAll(*anyVararg()) }
                assertThat(loadingChanges).containsExactly(true, false).inOrder()
            }

        @Test
        fun `GIVEN no campaign offer WHEN dialog dismissed THEN exit callback invoked`() = runTest {
            // Arrange
            coEvery { getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY) } returns null.right()
            val messages = mutableListOf<DialogMessage>()
            every { uiMessageSender.send(capture(messages)) } returns Unit

            // Act
            starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)
            messages.single().onDismissRequest()

            // Assert
            assertThat(exitCount).isEqualTo(1)
        }

        @Test
        fun `GIVEN offers request fails WHEN startOnboarding THEN snackbar shown AND KYC not opened`() =
            runTest {
                // Arrange
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY)
                } returns TangemPayApiError.Unspecified.left()

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                verify(exactly = 1) { uiMessageSender.send(any<SnackbarMessage>()) }
                coVerify(exactly = 0) { repository.createOrder(any(), any(), any()) }
                verify(exactly = 0) { router.replaceAll(*anyVararg()) }
                assertThat(loadingChanges).containsExactly(true, false).inOrder()
            }

        @Test
        fun `GIVEN order creation fails WHEN startOnboarding THEN snackbar shown AND KYC not opened`() =
            runTest {
                // Arrange
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY)
                } returns campaignOffer().right()
                coEvery {
                    repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, any())
                } returns TangemPayApiError.Unspecified.left()

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                verify(exactly = 1) { uiMessageSender.send(any<SnackbarMessage>()) }
                verify(exactly = 0) { router.replaceAll(*anyVararg()) }
                assertThat(loadingChanges).containsExactly(true, false).inOrder()
            }

        @Test
        fun `GIVEN campaign offer WHEN checkCustomerInfo continues to KYC THEN order created before residency`() =
            runTest {
                // Arrange
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY)
                } returns campaignOffer().right()
                coEvery {
                    repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, any())
                } returns ORDER_ID.right()

                // Act
                starter.checkCustomerInfo(
                    userWalletId = USER_WALLET_ID,
                    mode = TangemPayOnboardingStarter.Mode.ContinueToKyc,
                    campaignKey = CAMPAIGN_KEY,
                    callbacks = callbacks,
                )

                // Assert
                coVerify(exactly = 1) {
                    repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, any())
                }
                verify(exactly = 1) {
                    router.replaceAll(
                        WalletFeatureEntry,
                        TangemPayEligibilityFeatureEntry(
                            userWalletId = USER_WALLET_ID,
                        ),
                        onComplete = any(),
                    )
                }
            }

    }

    @Nested
    inner class ApprovedCustomer {

        @Test
        fun `GIVEN approved customer and a handler WHEN checkCustomerInfo THEN handler invoked instead of exit`() =
            runTest {
                // Arrange
                givenApprovedCustomer()

                // Act
                starter.checkCustomerInfo(
                    userWalletId = USER_WALLET_ID,
                    mode = TangemPayOnboardingStarter.Mode.StartOnboarding,
                    campaignKey = CAMPAIGN_KEY,
                    callbacks = callbacks,
                )

                // Assert
                assertThat(approvedCustomers).containsExactly(USER_WALLET_ID)
                assertThat(exitCount).isEqualTo(0)
                coVerify(exactly = 0) { produceInitialDataUseCase(any()) }
                coVerify(exactly = 0) { getCustomerOffersUseCase.campaignOffer(any(), any()) }
                coVerify(exactly = 0) { repository.createOrder(any(), any(), any()) }
            }

        @Test
        fun `GIVEN approved customer and a handler WHEN startOnboarding THEN handler invoked after re-auth`() =
            runTest {
                // Arrange
                givenApprovedCustomer()

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                assertThat(approvedCustomers).containsExactly(USER_WALLET_ID)
                assertThat(exitCount).isEqualTo(0)
                coVerify(exactly = 1) { produceInitialDataUseCase(USER_WALLET_ID) }
                coVerify(exactly = 0) { getCustomerOffersUseCase.campaignOffer(any(), any()) }
                coVerify(exactly = 0) { repository.createOrder(any(), any(), any()) }
            }

        @Test
        fun `GIVEN approved customer and no handler WHEN checkCustomerInfo THEN exit`() = runTest {
            // Arrange
            givenApprovedCustomer()

            // Act
            starter.checkCustomerInfo(
                userWalletId = USER_WALLET_ID,
                mode = TangemPayOnboardingStarter.Mode.StartOnboarding,
                campaignKey = null,
                callbacks = callbacksWithoutApprovedHandler,
            )

            // Assert
            assertThat(exitCount).isEqualTo(1)
            assertThat(approvedCustomers).isEmpty()
        }

        @Test
        fun `GIVEN approved customer and no handler WHEN startOnboarding THEN exit`() = runTest {
            // Arrange
            givenApprovedCustomer()

            // Act
            starter.startOnboarding(USER_WALLET_ID, campaignKey = null, callbacksWithoutApprovedHandler)

            // Assert
            assertThat(exitCount).isEqualTo(1)
            assertThat(approvedCustomers).isEmpty()
        }

        private fun givenApprovedCustomer() {
            coEvery { repository.getCustomerInfo(USER_WALLET_ID) } returns customerInfo(KycStatus.APPROVED).right()
        }
    }

    @Nested
    inner class RegularOnboarding {

        @Test
        fun `GIVEN no campaign WHEN startOnboarding THEN offers not requested AND residency step opened`() =
            runTest {
                // Act
                starter.startOnboarding(USER_WALLET_ID, campaignKey = null, callbacks)

                // Assert
                coVerify(exactly = 0) { getCustomerOffersUseCase.campaignOffer(any(), any()) }
                coVerify(exactly = 0) { repository.createOrder(any(), any(), any()) }
                verify(exactly = 1) {
                    router.replaceAll(
                        WalletFeatureEntry,
                        TangemPayEligibilityFeatureEntry(
                            userWalletId = USER_WALLET_ID,
                        ),
                        onComplete = any(),
                    )
                }
                verify(exactly = 0) {
                    router.replaceAll(WalletFeatureEntry, ofType<KycFeatureEntry>(), onComplete = any())
                }
            }

        @Test
        fun `GIVEN initial data fails WHEN startOnboarding THEN snackbar shown AND loading reset AND KYC not opened`() =
            runTest {
                // Arrange
                coEvery { produceInitialDataUseCase(USER_WALLET_ID) } returns RuntimeException("boom").left()

                // Act
                starter.startOnboarding(USER_WALLET_ID, campaignKey = null, callbacks)

                // Assert
                verify(exactly = 1) { uiMessageSender.send(any<SnackbarMessage>()) }
                assertThat(loadingChanges).containsExactly(true, false).inOrder()
                verify(exactly = 0) { router.replaceAll(*anyVararg()) }
            }

        @Test
        fun `GIVEN customer info fails after re-auth WHEN startOnboarding THEN snackbar shown AND KYC not opened`() =
            runTest {
                // Arrange
                coEvery { repository.getCustomerInfo(USER_WALLET_ID) } returns TangemPayApiError.ServerUnavailable.left()

                // Act
                starter.startOnboarding(USER_WALLET_ID, campaignKey = null, callbacks)

                // Assert
                verify(exactly = 1) { uiMessageSender.send(any<SnackbarMessage>()) }
                assertThat(loadingChanges).containsExactly(true, false).inOrder()
                verify(exactly = 0) { router.replaceAll(*anyVararg()) }
            }
    }

    @Nested
    inner class ProceedWithWallets {

        @Test
        fun `GIVEN no wallets WHEN proceedWithWallets THEN exits AND wallet selector not requested`() = runTest {
            // Act
            starter.proceedWithWallets(
                walletsIds = emptyList(),
                mode = TangemPayOnboardingStarter.Mode.StartOnboarding,
                campaignKey = null,
                callbacks = callbacks,
            )

            // Assert
            assertThat(exitCount).isEqualTo(1)
            assertThat(requestedWalletsIds).isNull()
            coVerify(exactly = 0) { repository.getCustomerInfo(any()) }
        }

        @Test
        fun `GIVEN single wallet WHEN proceedWithWallets THEN customer info checked for it`() = runTest {
            // Act
            starter.proceedWithWallets(
                walletsIds = listOf(USER_WALLET_ID),
                mode = TangemPayOnboardingStarter.Mode.ContinueToKyc,
                campaignKey = null,
                callbacks = callbacks,
            )

            // Assert
            coVerify(exactly = 1) { repository.getCustomerInfo(USER_WALLET_ID) }
            assertThat(requestedWalletsIds).isNull()
        }

        @Test
        fun `GIVEN several wallets WHEN proceedWithWallets THEN wallet selector requested`() = runTest {
            // Arrange
            val walletsIds = listOf(USER_WALLET_ID, UserWalletId("022"))

            // Act
            starter.proceedWithWallets(
                walletsIds = walletsIds,
                mode = TangemPayOnboardingStarter.Mode.StartOnboarding,
                campaignKey = CAMPAIGN_KEY,
                callbacks = callbacks,
            )

            // Assert
            assertThat(requestedWalletsIds).isEqualTo(walletsIds)
            coVerify(exactly = 0) { repository.getCustomerInfo(any()) }
        }
    }

    @Nested
    inner class CreateHotWallet {

        @Test
        fun `GIVEN creation not supported WHEN createHotWallet THEN home opened AND wallet not created`() = runTest {
            // Arrange
            every { isHotWalletCreationSupported() } returns false
            every { isHotWalletCreationSupported.getLeastVersionName() } returns "Android 10"

            // Act
            val actual = starter.createHotWallet(onLoadingChange = {})

            // Assert
            assertThat(actual).isNull()
            verify(exactly = 1) { router.replaceCurrent(IntroductionFeatureEntry()) }
            coVerify(exactly = 0) { createHotWalletUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN creation succeeds WHEN createHotWallet THEN wallet returned`() = runTest {
            // Arrange
            val userWallet: UserWallet.Hot = mockk()
            every { isHotWalletCreationSupported() } returns true
            coEvery { createHotWalletUseCase(any(), any()) } returns userWallet.right()

            // Act
            val actual = starter.createHotWallet(onLoadingChange = {})

            // Assert
            assertThat(actual).isSameInstanceAs(userWallet)
            verify(exactly = 0) { uiMessageSender.send(any()) }
        }

        @Test
        fun `GIVEN creation fails WHEN createHotWallet THEN dialog shown AND loading reset AND null returned`() =
            runTest {
                // Arrange
                every { isHotWalletCreationSupported() } returns true
                coEvery { createHotWalletUseCase(any(), any()) } returns
                    CreateHotWalletError.Failed(RuntimeException("boom")).left()

                // Act
                val actual = starter.createHotWallet(onLoadingChange = callbacks.onLoadingChange)

                // Assert
                assertThat(actual).isNull()
                assertThat(loadingChanges).containsExactly(false)
                verify(exactly = 1) { uiMessageSender.send(any<DialogMessage>()) }
            }

        @Test
        fun `GIVEN hot wallets limit reached WHEN createHotWallet THEN limit reported AND dialog shown`() =
            runTest {
                // Arrange
                every { isHotWalletCreationSupported() } returns true
                coEvery { createHotWalletUseCase(any(), any()) } returns CreateHotWalletError.LimitReached.left()
                val dialog = slot<DialogMessage>()
                every { uiMessageSender.send(capture(dialog)) } just runs

                // Act
                val actual = starter.createHotWallet(onLoadingChange = callbacks.onLoadingChange)

                // Assert
                assertThat(actual).isNull()
                assertThat(loadingChanges).containsExactly(false)
                assertThat(dialog.captured.message).isEqualTo(Dialogs.hotWalletsLimitReachedDialog().message)
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        NoticeMobileWalletLimit(
                            type = NoticeMobileWalletLimit.Type.Create,
                            limit = NoticeMobileWalletLimit.Limit.MobileWallets,
                        ),
                    )
                }
            }
    }

    @Nested
    inner class ResidencyStep {

        @Test
        fun `GIVEN back stack kept WHEN startOnboarding THEN residency replaces only current screen`() = runTest {
            // Arrange
            val keepingCallbacks = TangemPayOnboardingStarter.Callbacks(
                onLoadingChange = { isLoading -> loadingChanges += isLoading },
                onExit = { exitCount++ },
                backStack = BackStack.KeepUntilKyc,
            )

            // Act
            starter.startOnboarding(USER_WALLET_ID, campaignKey = null, keepingCallbacks)

            // Assert
            verify(exactly = 1) {
                router.replaceCurrent(
                    TangemPayEligibilityFeatureEntry(
                        userWalletId = USER_WALLET_ID,
                    ),
                    onComplete = any(),
                )
            }
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
        }

        @Test
        fun `GIVEN USD account Sell entry WHEN onboarding reaches residency THEN carries token back stack into KYC`() =
            runTest {
                // Arrange
                val sellCallbacks = TangemPayOnboardingStarter.Callbacks(
                    onLoadingChange = {},
                    onExit = {},
                    backStack = BackStack.KeepCaller,
                )

                // Act
                starter.startOnboarding(USER_WALLET_ID, campaignKey = null, sellCallbacks)

                // Assert
                verify(exactly = 1) {
                    router.replaceCurrent(
                        TangemPayEligibilityFeatureEntry(
                            userWalletId = USER_WALLET_ID,
                            shouldPreserveStackThroughKyc = true,
                        ),
                        onComplete = any(),
                    )
                }
            }

        @Test
        fun `GIVEN campaign WHEN startOnboarding THEN order created before residency`() =
            runTest {
                // Arrange
                coEvery {
                    getCustomerOffersUseCase.campaignOffer(USER_WALLET_ID, CAMPAIGN_KEY)
                } returns campaignOffer().right()
                coEvery {
                    repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, any())
                } returns ORDER_ID.right()

                // Act
                starter.startOnboarding(USER_WALLET_ID, CAMPAIGN_KEY, callbacks)

                // Assert
                coVerify(exactly = 1) {
                    repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, any())
                }
                verify(exactly = 1) {
                    router.replaceAll(
                        WalletFeatureEntry,
                        TangemPayEligibilityFeatureEntry(
                            userWalletId = USER_WALLET_ID,
                        ),
                        onComplete = any(),
                    )
                }
            }

        @Test
        fun `GIVEN wallet and source WHEN openKyc THEN KYC opened directly with that source`() = runTest {
            // Act
            starter.openKyc(USER_WALLET_ID, REJECTED_SHEET_ORIGIN)

            // Assert
            verify(exactly = 1) {
                router.replaceAll(
                    WalletFeatureEntry,
                    KycFeatureEntry(USER_WALLET_ID, REJECTED_SHEET_ORIGIN),
                    onComplete = any(),
                )
            }
        }
    }

    private fun customerInfo(kycStatus: KycStatus) = CustomerInfo(
        customerId = "cust_1",
        paymentAccount = null,
        productInstances = emptyList(),
        cards = emptyList(),
        kycStatus = kycStatus,
        state = CustomerInfo.State.NEW,
        fiatBalance = null,
        tariffPlan = null,
    )

    private fun campaignOffer(specificationName: String = SPECIFICATION_NAME) = Offer(
        type = Offer.Type.CARD_ISSUE_VIRTUAL_RAIN_DEEPLINK,
        fee = Offer.Fee(amount = BigDecimal.ZERO, currency = Currency.getInstance("USD")),
        data = Offer.Data(specificationName = specificationName, orderType = ORDER_TYPE),
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val OTHER_USER_WALLET_ID = UserWalletId("022")
        val ORDER_TYPE = OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC_V2
        const val CAMPAIGN_KEY = "tpay_for_oxford"
        const val SPECIFICATION_NAME = "SP_000009"
        const val OTHER_SPECIFICATION_NAME = "SP_000010"
        val CAMPAIGN_REQUEST = CustomerOrderRequest.CardIssue(
            type = ORDER_TYPE,
            specificationName = SPECIFICATION_NAME,
            deeplinkValue = CAMPAIGN_KEY,
        )
        const val ORDER_ID = "order_1"
    }
}

private val REJECTED_SHEET_ORIGIN = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)