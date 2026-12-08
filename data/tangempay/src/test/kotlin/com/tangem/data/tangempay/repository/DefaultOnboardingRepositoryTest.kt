package com.tangem.data.tangempay.repository

import androidx.datastore.preferences.core.emptyPreferences
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.tangempay.analytics.TangemPayKycAnalyticsSender
import com.tangem.data.tangempay.analytics.TangemPayUserPropertiesSender
import com.tangem.data.tangempay.store.CashbackSummaryStore
import com.tangem.data.tangempay.store.DefaultTangemPayKycStore
import com.tangem.data.tangempay.store.TangemPayStorage
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.AccountFee
import com.tangem.domain.tangempay.model.AccountFeeGroupType
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.model.TangemPayAuthTokens
import com.tangem.domain.tangempay.model.TangemPayInitialCredentials
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.domain.tangempay.order.OrderPoller
import com.tangem.domain.tangempay.order.OrdersStore
import com.tangem.domain.tangempay.repository.TangemPayKycStore
import com.tangem.domain.wallets.derivations.DerivationsRepository
import com.tangem.domain.tangempay.datasource.TangemPayAuthDataSource
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.spend.datasource.tangempay.TangemPayApi
import com.tangem.spend.datasource.tangempay.models.request.OrderRequest
import com.tangem.spend.datasource.tangempay.models.response.BankCredentialsListResponse
import com.tangem.spend.datasource.tangempay.models.response.BankCredentialsResponse
import com.tangem.spend.datasource.tangempay.models.response.CustomerMeResponse
import com.tangem.spend.datasource.tangempay.models.response.FeesResponse
import com.tangem.spend.datasource.tangempay.models.response.OrderResponse
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.test.mock.tangempay.MockBankCredentials
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import dagger.Lazy
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.IOException
import java.math.BigDecimal

internal class DefaultOnboardingRepositoryTest {

    private val tangemPayApi: TangemPayApi = mockk()
    private val requestHelper: TangemPayRequestPerformer = mockk()
    private val tangemPayStorage: TangemPayStorage = mockk(relaxed = true)
    private val cashbackSummaryStore: CashbackSummaryStore = mockk(relaxed = true)
    private val userPropertiesSender: TangemPayUserPropertiesSender = mockk(relaxed = true)
    private val orderPoller: OrderPoller = mockk(relaxed = true)
    private val ordersStore: OrdersStore = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val derivationsRepository: DerivationsRepository = mockk(relaxed = true)
    private val authDataSource: TangemPayAuthDataSource = mockk()
    private val kycStore = DefaultTangemPayKycStore(
        prefs = createAppPreferencesStore(
            dispatchers = TestingCoroutineDispatcherProvider(),
            preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
        ),
        spendPreferencesKeys = SpendPreferencesKeys(),
    )

    private val repository = createRepository(kycStore = kycStore)

    private fun createRepository(kycStore: TangemPayKycStore) = DefaultOnboardingRepository(
        dispatcherProvider = TestingCoroutineDispatcherProvider(),
        tangemPayApi = tangemPayApi,
        requestHelper = requestHelper,
        tangemPayStorage = tangemPayStorage,
        authDataSource = authDataSource,
        cardFrozenStateStore = mockk(relaxed = true),
        userWalletsListRepository = mockk(relaxed = true),
        paymentAccountStatusStore = mockk(relaxed = true),
        txHistoryItemsStore = mockk(relaxed = true),
        cashbackSummaryStore = cashbackSummaryStore,
        customerInfoStore = mockk(relaxed = true),
        derivationsRepository = derivationsRepository,
        userPropertiesSender = userPropertiesSender,
        orderPoller = Lazy { orderPoller },
        ordersStore = ordersStore,
        kycAnalyticsSender = TangemPayKycAnalyticsSender(analytics = analytics, kycStore = kycStore),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(
            tangemPayApi,
            requestHelper,
            tangemPayStorage,
            cashbackSummaryStore,
            userPropertiesSender,
            orderPoller,
            ordersStore,
            analytics,
            derivationsRepository,
            authDataSource,
        )

        coEvery {
            requestHelper.performRequest<Any>(userWalletId = any(), requestBlock = any())
        } coAnswers {
            val block = secondArg<suspend (String) -> ApiResponse<Any>>()
            when (val response = block(AUTH_HEADER)) {
                is ApiResponse.Success -> response.data.right()
                is ApiResponse.Error -> TangemPayApiError.Unspecified.left()
            }
        }
        coEvery { requestHelper.getCustomerWalletAddress(USER_WALLET_ID) } returns WALLET_ADDRESS
        coEvery { tangemPayStorage.getOrderId(WALLET_ADDRESS) } returns null
        coEvery { tangemPayStorage.isCampaignOrder(WALLET_ADDRESS) } returns false
        coEvery { tangemPayApi.createOrder(any(), any(), any()) } returns
            ApiResponse.Success(orderResponse(NEW_ORDER_ID))
    }

    @Nested
    inner class StoreInitialData {

        @Test
        fun `GIVEN initial data WHEN storeInitialData THEN stores money account key before credentials`() =
            runTest {
                // Arrange
                val authTokens: TangemPayAuthTokens = mockk()
                val moneyAccountKeys = mapOf(ByteArrayKey(byteArrayOf(1)) to ExtendedPublicKeysMap(emptyMap()))
                val initialData = TangemPayInitialData(
                    initialCredentials = TangemPayInitialCredentials(
                        customerWalletAddress = WALLET_ADDRESS,
                        authTokens = authTokens,
                    ),
                    moneyAccountDerivedKeys = moneyAccountKeys,
                )

                // Act
                repository.storeInitialData(userWalletId = USER_WALLET_ID, initialData = initialData)

                // Assert
                coVerifyOrder {
                    derivationsRepository.storeDerivedKeys(USER_WALLET_ID, moneyAccountKeys)
                    tangemPayStorage.storeCheckCustomerWalletResult(USER_WALLET_ID, true)
                    tangemPayStorage.storeCustomerWalletAddress(USER_WALLET_ID, WALLET_ADDRESS)
                    tangemPayStorage.storeAuthTokens(WALLET_ADDRESS, authTokens)
                }
            }
    }

    @Nested
    inner class ProduceHotInitialData {

        private val hotWallet: UserWallet.Hot = mockk {
            every { walletId } returns USER_WALLET_ID
        }
        private val unlockHotWallet: UnlockHotWallet = mockk()

        @Test
        fun `GIVEN data produced with the given unlock WHEN produceHotInitialData THEN Right AND data stored for the wallet`() =
            runTest {
                // Arrange
                val authTokens: TangemPayAuthTokens = mockk()
                val moneyAccountKeys = mapOf(ByteArrayKey(byteArrayOf(1)) to ExtendedPublicKeysMap(emptyMap()))
                val initialData = TangemPayInitialData(
                    initialCredentials = TangemPayInitialCredentials(
                        customerWalletAddress = WALLET_ADDRESS,
                        authTokens = authTokens,
                    ),
                    moneyAccountDerivedKeys = moneyAccountKeys,
                )
                coEvery { authDataSource.produceHotInitialData(hotWallet, unlockHotWallet) } returns
                    initialData.right()

                // Act
                val actual = repository.produceHotInitialData(hotWallet = hotWallet, unlockHotWallet = unlockHotWallet)

                // Assert
                assertThat(actual).isEqualTo(Unit.right())
                coVerifyOrder {
                    derivationsRepository.storeDerivedKeys(USER_WALLET_ID, moneyAccountKeys)
                    tangemPayStorage.storeCheckCustomerWalletResult(USER_WALLET_ID, true)
                    tangemPayStorage.storeAuthTokens(WALLET_ADDRESS, authTokens)
                }
            }

        @Test
        fun `GIVEN data cannot be produced WHEN produceHotInitialData THEN source error returned AND nothing stored`() =
            runTest {
                // Arrange
                val error = IllegalStateException("unlock")
                coEvery { authDataSource.produceHotInitialData(hotWallet, unlockHotWallet) } returns error.left()

                // Act
                val actual = repository.produceHotInitialData(hotWallet = hotWallet, unlockHotWallet = unlockHotWallet)

                // Assert
                assertThat(actual).isEqualTo(error.left())
                coVerify(exactly = 0) { derivationsRepository.storeDerivedKeys(any(), any()) }
                coVerify(exactly = 0) { tangemPayStorage.storeAuthTokens(any(), any()) }
            }

        @Test
        fun `GIVEN storing throws WHEN produceHotInitialData THEN storing error returned`() = runTest {
            // Arrange
            val error = IllegalStateException("storage")
            val initialData = TangemPayInitialData(
                initialCredentials = TangemPayInitialCredentials(
                    customerWalletAddress = WALLET_ADDRESS,
                    authTokens = mockk(),
                ),
                moneyAccountDerivedKeys = emptyMap(),
            )
            coEvery { authDataSource.produceHotInitialData(hotWallet, unlockHotWallet) } returns initialData.right()
            coEvery { derivationsRepository.storeDerivedKeys(USER_WALLET_ID, any()) } throws error

            // Act
            val actual = repository.produceHotInitialData(hotWallet = hotWallet, unlockHotWallet = unlockHotWallet)

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
            assertThat(actual.leftOrNull()).hasMessageThat().isEqualTo("storage")
        }
    }

    @Nested
    inner class GetCustomerInfo {

        @Test
        fun `GIVEN customer returned WHEN getCustomerInfo THEN user properties reported from it`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getCustomerMe(any()) } returns ApiResponse.Success(
                CustomerMeResponse(
                    result = CustomerMeResponse.Result(
                        id = "customer",
                        state = "ACTIVE",
                        createdAt = "2026-10-29T10:00:00Z",
                        paymentAccount = null,
                        kyc = null,
                        balance = null,
                        productInstances = emptyList(),
                        cards = emptyList(),
                    ),
                ),
            )

            // Act
            val customerInfo = repository.getCustomerInfo(USER_WALLET_ID).getOrNull()

            // Assert
            assertThat(customerInfo).isNotNull()
            verify(exactly = 1) { userPropertiesSender.onCustomerInfoFetched(USER_WALLET_ID, customerInfo!!) }
        }

        @Test
        fun `GIVEN backend error WHEN getCustomerInfo THEN user properties untouched`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getCustomerMe(any()) } returns
                ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<CustomerMeResponse>

            // Act
            repository.getCustomerInfo(USER_WALLET_ID)

            // Assert
            verify(exactly = 0) { userPropertiesSender.onCustomerInfoFetched(any(), any()) }
        }

        @Test
        fun `GIVEN active customer and all instances deactivated WHEN getCustomerInfo THEN not marked deactivated`() =
            runTest {
                // Arrange
                coEvery { tangemPayApi.getCustomerMe(any()) } returns customerMeResponse(
                    state = "ACTIVE",
                    productInstances = listOf(
                        productInstance(
                            id = "pi_card",
                            cardId = "card_1",
                            specificationDataType = CustomerMeResponse.ProductInstance.SpecificationDataType.CARD,
                        ),
                        productInstance(
                            id = "pi_account",
                            cardId = null,
                            specificationDataType = CustomerMeResponse.ProductInstance.SpecificationDataType.ACCOUNT,
                        ),
                    ),
                )

                // Act
                repository.getCustomerInfo(USER_WALLET_ID)

                // Assert
                coVerify(exactly = 0) { tangemPayStorage.storeIsTangemPayDeactivated(any()) }
            }

        @Test
        fun `GIVEN former customer WHEN getCustomerInfo THEN marked deactivated`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getCustomerMe(any()) } returns customerMeResponse(
                state = "FORMER",
                productInstances = emptyList(),
            )

            // Act
            repository.getCustomerInfo(USER_WALLET_ID)

            // Assert
            coVerify(exactly = 1) { tangemPayStorage.storeIsTangemPayDeactivated(USER_WALLET_ID) }
        }

        private fun customerMeResponse(
            state: String,
            productInstances: List<CustomerMeResponse.ProductInstance>,
        ): ApiResponse<CustomerMeResponse> = ApiResponse.Success(
            CustomerMeResponse(
                result = CustomerMeResponse.Result(
                    id = "customer",
                    state = state,
                    createdAt = "2026-10-29T10:00:00Z",
                    paymentAccount = null,
                    kyc = null,
                    balance = null,
                    productInstances = productInstances,
                    cards = emptyList(),
                ),
            ),
        )

        private fun productInstance(
            id: String,
            cardId: String?,
            specificationDataType: CustomerMeResponse.ProductInstance.SpecificationDataType,
            status: CustomerMeResponse.ProductInstance.Status = CustomerMeResponse.ProductInstance.Status.DEACTIVATED,
        ) = CustomerMeResponse.ProductInstance(
            id = id,
            cardId = cardId,
            status = status,
            updatedAt = "2026-10-29T10:00:00Z",
            paymentAccountId = "pa_1",
            displayName = null,
            actualCardLimit = null,
            adminCardLimit = null,
            specificationDataType = specificationDataType,
        )
    }

    @Nested
    inner class KycRejectedAnalytics {

        private val kycStoreMock: TangemPayKycStore = mockk()

        @Test
        fun `GIVEN kyc rejected for the first time WHEN getCustomerInfo THEN kyc rejected sent`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getCustomerMe(any()) } returns customerMeResponse(kycStatus = "declined")

            // Act
            repository.getCustomerInfo(USER_WALLET_ID)

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
        }

        @Test
        fun `GIVEN kyc rejected already reported WHEN getCustomerInfo returns rejected again THEN not sent again`() =
            runTest {
                // Arrange
                coEvery { tangemPayApi.getCustomerMe(any()) } returns customerMeResponse(kycStatus = "declined")

                // Act
                repository.getCustomerInfo(USER_WALLET_ID)
                repository.getCustomerInfo(USER_WALLET_ID)

                // Assert
                verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN kyc rejected then pending WHEN getCustomerInfo returns rejected again THEN sent twice`() =
            runTest {
                // Arrange
                coEvery { tangemPayApi.getCustomerMe(any()) } returnsMany listOf(
                    customerMeResponse(kycStatus = "declined"),
                    customerMeResponse(kycStatus = "in_progress"),
                    customerMeResponse(kycStatus = "declined"),
                )

                // Act
                repeat(times = 3) { repository.getCustomerInfo(USER_WALLET_ID) }

                // Assert
                verify(exactly = 2) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN kyc approved WHEN getCustomerInfo twice THEN passed event sent each time`() =
            runTest {
                // Arrange
                coEvery { tangemPayApi.getCustomerMe(any()) } returns customerMeResponse(kycStatus = "approved")

                // Act
                repeat(times = 2) { repository.getCustomerInfo(USER_WALLET_ID) }

                // Assert
                verify(exactly = 2) { analytics.send(TangemPayAnalyticsEvents.KycPassedAndOrderCreated()) }
                verify(exactly = 0) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN kyc store fails WHEN getCustomerInfo returns rejected THEN info returned and not sent`() =
            runTest {
                // Arrange
                coEvery { tangemPayApi.getCustomerMe(any()) } returns customerMeResponse(kycStatus = "declined")
                coEvery { kycStoreMock.getAndSetKycStatus(any(), any()) } throws IOException("disk")

                // Act
                val result = createRepository(kycStore = kycStoreMock).getCustomerInfo(USER_WALLET_ID)

                // Assert
                assertThat(result.leftOrNull()).isNull()
                coVerify(exactly = 1) { kycStoreMock.getAndSetKycStatus(USER_WALLET_ID, KycStatus.REJECTED) }
                verify(exactly = 0) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN unknown kyc status WHEN getCustomerInfo THEN kyc status not remembered`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getCustomerMe(any()) } returns customerMeResponse(kycStatus = null)

            // Act
            val result = createRepository(kycStore = kycStoreMock).getCustomerInfo(USER_WALLET_ID)

            // Assert
            assertThat(result.leftOrNull()).isNull()
            coVerify(exactly = 0) { kycStoreMock.getAndSetKycStatus(any(), any()) }
        }

        private fun customerMeResponse(kycStatus: String?): ApiResponse<CustomerMeResponse> = ApiResponse.Success(
            CustomerMeResponse(
                result = CustomerMeResponse.Result(
                    id = "customer",
                    state = "ACTIVE",
                    createdAt = "2026-10-29T10:00:00Z",
                    paymentAccount = null,
                    kyc = kycStatus?.let { status ->
                        CustomerMeResponse.Kyc(
                            id = "kyc",
                            provider = "sumsub",
                            status = status,
                            risk = "low",
                            reviewAnswer = "",
                            createdAt = "2026-10-29T10:00:00Z",
                        )
                    },
                    balance = null,
                    productInstances = emptyList(),
                    cards = emptyList(),
                ),
            ),
        )
    }

    @Nested
    inner class CreateOrderBody {

        @Test
        fun `GIVEN no reusable order WHEN createOrder THEN the caller's idempotency key is passed to the header`() =
            runTest {
                // Act
                repository.createOrder(USER_WALLET_ID, REGULAR_REQUEST, IDEMPOTENCY_KEY)

                // Assert
                coVerify(exactly = 1) { tangemPayApi.createOrder(AUTH_HEADER, IDEMPOTENCY_KEY, any()) }
            }

        @Test
        fun `GIVEN campaign params WHEN createOrder THEN body carries deeplink value, specification and type`() =
            runTest {
                // Arrange
                val body = slot<OrderRequest>()
                coEvery { tangemPayApi.createOrder(any(), any(), capture(body)) } returns
                    ApiResponse.Success(orderResponse(NEW_ORDER_ID))

                // Act
                val actual = repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, IDEMPOTENCY_KEY)

                // Assert
                assertThat(actual).isEqualTo(NEW_ORDER_ID.right())
                assertThat(body.captured.data).isEqualTo(
                    OrderRequest.VirtualCardIssueKycV2(
                        customerWalletAddress = WALLET_ADDRESS,
                        specificationName = CAMPAIGN_SPECIFICATION,
                        deeplinkValue = CAMPAIGN_KEY,
                    ),
                )
                coVerify(exactly = 1) { tangemPayStorage.storeOrderId(WALLET_ADDRESS, NEW_ORDER_ID, true) }
            }

        @Test
        fun `GIVEN request without deeplink WHEN createOrder THEN body has no deeplink AND order stored as regular`() =
            runTest {
                // Arrange
                val body = slot<OrderRequest>()
                coEvery { tangemPayApi.createOrder(any(), any(), capture(body)) } returns
                    ApiResponse.Success(orderResponse(NEW_ORDER_ID))

                // Act
                val actual = repository.createOrder(USER_WALLET_ID, REGULAR_REQUEST, IDEMPOTENCY_KEY)

                // Assert
                assertThat(actual).isEqualTo(NEW_ORDER_ID.right())
                assertThat(body.captured.data).isEqualTo(
                    OrderRequest.VirtualCardIssueKyc(
                        customerWalletAddress = WALLET_ADDRESS,
                        specificationName = REGULAR_SPECIFICATION,
                        deeplinkValue = null,
                    ),
                )
                coVerify(exactly = 1) { tangemPayStorage.storeOrderId(WALLET_ADDRESS, NEW_ORDER_ID, false) }
            }

        @Test
        fun `GIVEN backend error WHEN createOrder THEN error returned AND nothing stored`() = runTest {
            // Arrange
            coEvery { tangemPayApi.createOrder(any(), any(), any()) } returns
                ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<OrderResponse>

            // Act
            val actual = repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, IDEMPOTENCY_KEY)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.Unspecified.left())
            coVerify(exactly = 0) { tangemPayStorage.storeOrderId(any(), any(), any()) }
        }

        @Test
        fun `GIVEN response without result WHEN createOrder THEN error returned AND nothing stored`() = runTest {
            // Arrange
            coEvery { tangemPayApi.createOrder(any(), any(), any()) } returns
                ApiResponse.Success(OrderResponse(result = null))

            // Act
            val actual = repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, IDEMPOTENCY_KEY)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.UnknownWithoutCode.left())
            coVerify(exactly = 0) { tangemPayStorage.storeOrderId(any(), any(), any()) }
        }
    }

    @Nested
    inner class CreateVirtualAccountOrder {

        @Test
        fun `GIVEN created order WHEN createVirtualAccountOrder THEN the order id is returned`() = runTest {
            // Act
            val actual = createVirtualAccountOrder()

            // Assert
            assertThat(actual).isEqualTo(NEW_ORDER_ID.right())
        }

        @Test
        fun `GIVEN an idempotency key WHEN createVirtualAccountOrder THEN it is passed to the idempotency header`() =
            runTest {
                // Act
                createVirtualAccountOrder()

                // Assert
                coVerify(exactly = 1) { tangemPayApi.createOrder(AUTH_HEADER, IDEMPOTENCY_KEY, any()) }
            }

        @Test
        fun `GIVEN response without result WHEN createVirtualAccountOrder THEN error returned instead of a crash`() =
            runTest {
                // Arrange
                coEvery { tangemPayApi.createOrder(any(), any(), any()) } returns
                    ApiResponse.Success(OrderResponse(result = null))

                // Act
                val actual = createVirtualAccountOrder()

                // Assert
                assertThat(actual).isEqualTo(TangemPayApiError.UnknownWithoutCode.left())
            }

        private suspend fun createVirtualAccountOrder() = repository.createVirtualAccountOrder(
            userWalletId = USER_WALLET_ID,
            paymentAccountAddress = PAYMENT_ACCOUNT_ADDRESS,
            idempotencyKey = IDEMPOTENCY_KEY,
        )
    }

    @Nested
    inner class ReusableOrder {

        @Test
        fun `GIVEN stored active campaign order WHEN campaign createOrder THEN stored order returned`() = runTest {
            // Arrange
            coEvery { tangemPayStorage.getOrderId(WALLET_ADDRESS) } returns STORED_ORDER_ID
            coEvery { tangemPayStorage.isCampaignOrder(WALLET_ADDRESS) } returns true
            coEvery { tangemPayApi.getOrder(AUTH_HEADER, STORED_ORDER_ID) } returns
                ApiResponse.Success(orderResponse(STORED_ORDER_ID, OrderResponse.Result.Status.PROCESSING))

            // Act
            val actual = repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, IDEMPOTENCY_KEY)

            // Assert
            assertThat(actual).isEqualTo(STORED_ORDER_ID.right())
            coVerify(exactly = 0) { tangemPayApi.createOrder(any(), any(), any()) }
        }

        @Test
        fun `GIVEN stored active regular order WHEN campaign createOrder THEN campaign order created instead`() =
            runTest {
                // Arrange
                coEvery { tangemPayStorage.getOrderId(WALLET_ADDRESS) } returns STORED_ORDER_ID
                coEvery { tangemPayStorage.isCampaignOrder(WALLET_ADDRESS) } returns false

                // Act
                val actual = repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, IDEMPOTENCY_KEY)

                // Assert
                assertThat(actual).isEqualTo(NEW_ORDER_ID.right())
                coVerify(exactly = 0) { tangemPayApi.getOrder(any(), any()) }
                coVerify(exactly = 1) { tangemPayApi.createOrder(any(), any(), any()) }
                coVerify(exactly = 1) { tangemPayStorage.storeOrderId(WALLET_ADDRESS, NEW_ORDER_ID, true) }
            }

        @Test
        fun `GIVEN stored active regular order WHEN regular createOrder THEN stored order returned`() = runTest {
            // Arrange
            coEvery { tangemPayStorage.getOrderId(WALLET_ADDRESS) } returns STORED_ORDER_ID
            coEvery { tangemPayApi.getOrder(AUTH_HEADER, STORED_ORDER_ID) } returns
                ApiResponse.Success(orderResponse(STORED_ORDER_ID, OrderResponse.Result.Status.NEW))

            // Act
            val actual = repository.createOrder(USER_WALLET_ID, REGULAR_REQUEST, IDEMPOTENCY_KEY)

            // Assert
            assertThat(actual).isEqualTo(STORED_ORDER_ID.right())
            coVerify(exactly = 0) { tangemPayApi.createOrder(any(), any(), any()) }
        }

        @Test
        fun `GIVEN stored completed campaign order WHEN campaign createOrder THEN new campaign order created`() =
            runTest {
                // Arrange
                coEvery { tangemPayStorage.getOrderId(WALLET_ADDRESS) } returns STORED_ORDER_ID
                coEvery { tangemPayStorage.isCampaignOrder(WALLET_ADDRESS) } returns true
                coEvery { tangemPayApi.getOrder(AUTH_HEADER, STORED_ORDER_ID) } returns
                    ApiResponse.Success(orderResponse(STORED_ORDER_ID, OrderResponse.Result.Status.COMPLETED))

                // Act
                val actual = repository.createOrder(USER_WALLET_ID, CAMPAIGN_REQUEST, IDEMPOTENCY_KEY)

                // Assert
                assertThat(actual).isEqualTo(NEW_ORDER_ID.right())
                coVerify(exactly = 1) { tangemPayApi.createOrder(any(), any(), any()) }
            }
    }

    @Nested
    inner class DisableTangemPay {

        @Test
        fun `GIVEN backend accepts WHEN disableTangemPay THEN cached cashback summary removed`() = runTest {
            // Arrange
            coEvery { tangemPayApi.setTangemPayEnabledStatus(any(), any()) } returns ApiResponse.Success(Unit)

            // Act
            repository.disableTangemPay(USER_WALLET_ID)

            // Assert
            coVerify(exactly = 1) { cashbackSummaryStore.remove(listOf(USER_WALLET_ID)) }
        }

        @Test
        fun `GIVEN backend error WHEN disableTangemPay THEN cached cashback summary kept`() = runTest {
            // Arrange
            coEvery { tangemPayApi.setTangemPayEnabledStatus(any(), any()) } returns
                ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<Unit>

            // Act
            repository.disableTangemPay(USER_WALLET_ID)

            // Assert
            coVerify(exactly = 0) { cashbackSummaryStore.remove(any()) }
        }

        @Test
        fun `GIVEN backend accepts WHEN disableTangemPay THEN order polling stopped and stored orders cleared`() =
            runTest {
                // Arrange
                coEvery { tangemPayApi.setTangemPayEnabledStatus(any(), any()) } returns ApiResponse.Success(Unit)

                // Act
                repository.disableTangemPay(USER_WALLET_ID)

                // Assert
                verify(exactly = 1) { orderPoller.stopPolling(listOf(USER_WALLET_ID)) }
                coVerify(exactly = 1) { ordersStore.clear(USER_WALLET_ID) }
            }

        @Test
        fun `GIVEN backend error WHEN disableTangemPay THEN order polling and stored orders kept`() = runTest {
            // Arrange
            coEvery { tangemPayApi.setTangemPayEnabledStatus(any(), any()) } returns
                ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<Unit>

            // Act
            repository.disableTangemPay(USER_WALLET_ID)

            // Assert
            verify(exactly = 0) { orderPoller.stopPolling(any()) }
            coVerify(exactly = 0) { ordersStore.clear(any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetFees {

        @Test
        fun `GIVEN both groups WHEN getFees THEN converted and requested once for both`() = runTest {
            // Arrange
            val expectedGroups = listOf("ONRAMP", "OFFRAMP")
            val response = FeesResponse(
                result = listOf(
                    fee(type = "ACH_ONRAMP", group = "ONRAMP", paymentMethodId = "ACH", amount = BigDecimal("1.00")),
                    fee(type = "ACH_OFFRAMP", group = "OFFRAMP", paymentMethodId = "ACH", amount = BigDecimal("1.50")),
                ),
            )
            coEvery {
                tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = ACCOUNT_TYPE, groups = expectedGroups)
            } returns ApiResponse.Success(response)

            // Act
            val actual = repository.getFees(
                userWalletId = USER_WALLET_ID,
                product = PRODUCT,
                types = setOf(AccountFeeGroupType.ONRAMP, AccountFeeGroupType.OFFRAMP),
            )

            // Assert
            val expected = listOf(
                AccountFee(
                    type = "ACH_ONRAMP",
                    name = "ACH",
                    paymentMethodId = "ACH",
                    group = AccountFeeGroupType.ONRAMP,
                    calculationType = FeeCalculationType.FIXED,
                    amount = BigDecimal("1.00"),
                    currency = "USD",
                ),
                AccountFee(
                    type = "ACH_OFFRAMP",
                    name = "ACH",
                    paymentMethodId = "ACH",
                    group = AccountFeeGroupType.OFFRAMP,
                    calculationType = FeeCalculationType.FIXED,
                    amount = BigDecimal("1.50"),
                    currency = "USD",
                ),
            )
            assertThat(actual).isEqualTo(expected.right())
            coVerify(exactly = 1) {
                tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = ACCOUNT_TYPE, groups = expectedGroups)
            }
        }

        @Test
        fun `GIVEN incomplete entries WHEN getFees THEN they are dropped`() = runTest {
            // Arrange
            val response = FeesResponse(
                result = listOf(
                    fee(type = "ACH_ONRAMP", group = "ONRAMP", paymentMethodId = "ACH", amount = null),
                    fee(type = "ACH_ONRAMP", group = "ONRAMP", paymentMethodId = "ACH", currency = " "),
                ),
            )
            coEvery { tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = any(), groups = any()) } returns
                ApiResponse.Success(response)

            // Act
            val actual = repository.getFees(USER_WALLET_ID, PRODUCT, setOf(AccountFeeGroupType.ONRAMP))

            // Assert
            assertThat(actual).isEqualTo(emptyList<AccountFee>().right())
        }

        @Test
        fun `GIVEN lowercase group and no payment method WHEN getFees THEN group recognised and entry kept`() =
            runTest {
                // Arrange
                val response = FeesResponse(
                    result = listOf(fee(type = "ACH_ONRAMP", group = "onramp", paymentMethodId = null)),
                )
                coEvery { tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = any(), groups = any()) } returns
                    ApiResponse.Success(response)

                // Act
                val actual = repository.getFees(USER_WALLET_ID, PRODUCT, setOf(AccountFeeGroupType.ONRAMP))

                // Assert
                val expected = AccountFee(
                    type = "ACH_ONRAMP",
                    name = "ACH",
                    paymentMethodId = null,
                    group = AccountFeeGroupType.ONRAMP,
                    calculationType = FeeCalculationType.FIXED,
                    amount = BigDecimal.ONE,
                    currency = "USD",
                )
                assertThat(actual).isEqualTo(listOf(expected).right())
            }

        @Test
        fun `GIVEN percentage and missing calculation types WHEN getFees THEN missing one is fixed`() =
            runTest {
                // Arrange
                val response = FeesResponse(
                    result = listOf(
                        fee(
                            type = "SPEI_ONRAMP",
                            group = "ONRAMP",
                            paymentMethodId = "SPEI",
                            calculationType = "PERCENTAGE",
                        ),
                        fee(type = "ACH_ONRAMP", group = "ONRAMP", paymentMethodId = "ACH", calculationType = null),
                    ),
                )
                coEvery { tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = any(), groups = any()) } returns
                    ApiResponse.Success(response)

                // Act
                val actual = repository.getFees(USER_WALLET_ID, PRODUCT, setOf(AccountFeeGroupType.ONRAMP))

                // Assert
                val expected = listOf(
                    AccountFee(
                        type = "SPEI_ONRAMP",
                        name = "ACH",
                        paymentMethodId = "SPEI",
                        group = AccountFeeGroupType.ONRAMP,
                        calculationType = FeeCalculationType.PERCENTAGE,
                        amount = BigDecimal.ONE,
                        currency = "USD",
                    ),
                    AccountFee(
                        type = "ACH_ONRAMP",
                        name = "ACH",
                        paymentMethodId = "ACH",
                        group = AccountFeeGroupType.ONRAMP,
                        calculationType = FeeCalculationType.FIXED,
                        amount = BigDecimal.ONE,
                        currency = "USD",
                    ),
                )
                assertThat(actual).isEqualTo(expected.right())
            }

        @Test
        fun `GIVEN response without result WHEN getFees THEN error`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = any(), groups = any()) } returns
                ApiResponse.Success(FeesResponse(result = null))

            // Act
            val actual = repository.getFees(USER_WALLET_ID, PRODUCT, setOf(AccountFeeGroupType.ONRAMP))

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.UnknownWithoutCode.left())
        }

        @Test
        fun `GIVEN failing request WHEN getFees THEN api error`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = any(), groups = any()) } returns
                ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<FeesResponse>

            // Act
            val actual = repository.getFees(USER_WALLET_ID, PRODUCT, setOf(AccountFeeGroupType.ONRAMP))

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.Unspecified.left())
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN product WHEN getFees THEN fees requested for its account type`(
            model: FeesAccountTypeModel,
        ) = runTest {
            // Arrange
            coEvery {
                tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = model.expectedAccountType, groups = any())
            } returns ApiResponse.Success(FeesResponse(result = emptyList()))

            // Act
            repository.getFees(USER_WALLET_ID, model.product, setOf(AccountFeeGroupType.ONRAMP))

            // Assert
            coVerify(exactly = 1) {
                tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = model.expectedAccountType, groups = any())
            }
        }

        @Test
        fun `GIVEN percentage fee with a fixed part WHEN getFees THEN the fixed part is kept`() = runTest {
            // Arrange
            val response = FeesResponse(
                result = listOf(
                    fee(
                        type = "ACH_ONRAMP",
                        group = "ONRAMP",
                        paymentMethodId = "ACH",
                        calculationType = "PERCENTAGE",
                        fixedAmount = BigDecimal("0.50"),
                    ),
                ),
            )
            coEvery { tangemPayApi.getFees(authHeader = AUTH_HEADER, accountType = any(), groups = any()) } returns
                ApiResponse.Success(response)

            // Act
            val actual = repository.getFees(USER_WALLET_ID, PRODUCT, setOf(AccountFeeGroupType.ONRAMP))

            // Assert
            val expected = AccountFee(
                type = "ACH_ONRAMP",
                name = "ACH",
                paymentMethodId = "ACH",
                group = AccountFeeGroupType.ONRAMP,
                calculationType = FeeCalculationType.PERCENTAGE,
                amount = BigDecimal.ONE,
                currency = "USD",
                fixedAmount = BigDecimal("0.50"),
            )
            assertThat(actual).isEqualTo(listOf(expected).right())
        }

        private fun provideTestModels() = listOf(
            FeesAccountTypeModel(product = TangemPayProduct.PAYMENT_ACCOUNT, expectedAccountType = ACCOUNT_TYPE),
            FeesAccountTypeModel(product = TangemPayProduct.BANKING_ACCOUNT, expectedAccountType = "BANKING_ACCOUNT"),
        )

        private fun fee(
            type: String,
            group: String?,
            paymentMethodId: String?,
            calculationType: String? = "FIXED",
            amount: BigDecimal? = BigDecimal.ONE,
            currency: String? = "USD",
            fixedAmount: BigDecimal? = null,
        ) = FeesResponse.Fee(
            type = type,
            group = group,
            name = "ACH",
            paymentMethodId = paymentMethodId,
            calculationType = calculationType,
            amount = amount,
            fixedAmount = fixedAmount,
            currency = currency,
            description = "fee",
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetBankCredentials {

        @Test
        fun `GIVEN deposit fee and legacy fee WHEN getBankCredentials THEN the deposit fee is read`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getBankCredentials(AUTH_HEADER, PRODUCT_INSTANCE_ID) } returns
                ApiResponse.Success(BankCredentialsResponse(result = bankCredentialsResult()))

            // Act
            val actual = repository.getBankCredentials(USER_WALLET_ID, PRODUCT_INSTANCE_ID)

            // Assert
            val expected = BankCredentials.DepositFee(
                calculationType = FeeCalculationType.PERCENTAGE,
                amount = BigDecimal.ONE,
                fixedAmount = BigDecimal("0.50"),
                currency = "USD",
            )
            assertThat(actual.getOrNull()?.depositFee).isEqualTo(expected)
        }

        private fun bankCredentialsResult() = BankCredentialsResponse.Result(
            type = "fiat",
            beneficiaryName = null,
            beneficiaryAddress = null,
            beneficiaryBankName = null,
            beneficiaryBankAddress = null,
            accountNumber = "707613210122",
            routingNumber = null,
            rail = "ACH",
            transferMessage = null,
            fee = BankCredentialsResponse.LegacyFee(type = "flat", amount = "1.00"),
            depositFee = FeesResponse.Fee(
                type = "ACH_ONRAMP",
                group = "ONRAMP",
                name = "ACH",
                paymentMethodId = "ACH",
                calculationType = "PERCENTAGE",
                amount = BigDecimal.ONE,
                fixedAmount = BigDecimal("0.50"),
                currency = "USD",
                description = null,
            ),
            depositLimit = null,
            amountLimits = null,
            exchangeRate = null,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetAllBankCredentials {

        @Test
        fun `GIVEN fiat and onchain routes WHEN getAllBankCredentials THEN fiat routes converted in response order`() =
            runTest {
                // Arrange
                val response = BankCredentialsListResponse(
                    result = listOf(
                        bankCredentialsResult(type = "fiat", rail = "ACH", accountNumber = "707613210122"),
                        bankCredentialsResult(type = "onchain", rail = null, accountNumber = null),
                        bankCredentialsResult(type = "fiat", rail = "SPEI", accountNumber = "646180157000000004"),
                    ),
                )
                coEvery {
                    tangemPayApi.getAllBankCredentials(AUTH_HEADER, PRODUCT_INSTANCE_ID, "all")
                } returns ApiResponse.Success(response)

                // Act
                val actual = repository.getAllBankCredentials(USER_WALLET_ID, PRODUCT_INSTANCE_ID)

                // Assert
                val expected = listOf(
                    expectedCredentials(type = "fiat", rail = "ACH", accountNumber = "707613210122"),
                    expectedCredentials(type = "fiat", rail = "SPEI", accountNumber = "646180157000000004"),
                )
                assertThat(actual).isEqualTo(expected.right())
                coVerify(exactly = 1) { tangemPayApi.getAllBankCredentials(AUTH_HEADER, PRODUCT_INSTANCE_ID, "all") }
            }

        @Test
        fun `GIVEN uppercase type and a route without number WHEN getAllBankCredentials THEN complete route kept`() =
            runTest {
                // Arrange
                val response = BankCredentialsListResponse(
                    result = listOf(
                        bankCredentialsResult(type = "FIAT", rail = "ACH", accountNumber = "707613210122"),
                        bankCredentialsResult(type = "fiat", rail = "SPEI", accountNumber = " "),
                    ),
                )
                coEvery { tangemPayApi.getAllBankCredentials(AUTH_HEADER, PRODUCT_INSTANCE_ID, "all") } returns
                    ApiResponse.Success(response)

                // Act
                val actual = repository.getAllBankCredentials(USER_WALLET_ID, PRODUCT_INSTANCE_ID)

                // Assert
                val expected = listOf(expectedCredentials(type = "FIAT", rail = "ACH", accountNumber = "707613210122"))
                assertThat(actual).isEqualTo(expected.right())
            }

        @Test
        fun `GIVEN active sepa route WHEN getAllBankCredentials THEN it is converted`() = runTest {
            // Arrange
            val response = BankCredentialsListResponse(
                result = listOf(sepaResult(status = "ACTIVE", iban = "DE89370400440532013000")),
            )
            coEvery { tangemPayApi.getAllBankCredentials(AUTH_HEADER, PRODUCT_INSTANCE_ID, "all") } returns
                ApiResponse.Success(response)

            // Act
            val actual = repository.getAllBankCredentials(USER_WALLET_ID, PRODUCT_INSTANCE_ID)

            // Assert
            val expected = MockBankCredentials.bankCredentials(
                type = "sepa",
                beneficiaryName = "",
                beneficiaryAddress = "",
                beneficiaryBankName = "",
                beneficiaryBankAddress = "",
                accountNumber = "",
                routingNumber = "",
                rail = "SEPA",
                iban = "DE89370400440532013000",
                status = BankCredentials.Status.ACTIVE,
            )
            assertThat(actual).isEqualTo(listOf(expected).right())
        }

        @Test
        fun `GIVEN deposit and legacy fee WHEN getAllBankCredentials THEN deposit fee read`() = runTest {
            // Arrange
            val route = sepaResult(status = "ACTIVE", iban = "DE89370400440532013000").copy(
                fee = BankCredentialsResponse.LegacyFee(type = "flat", amount = "5.00"),
                depositFee = FeesResponse.Fee(
                    type = "SEPA_ONRAMP",
                    group = "ONRAMP",
                    name = "SEPA",
                    paymentMethodId = null,
                    calculationType = "FIXED",
                    amount = BigDecimal("1.00"),
                    fixedAmount = null,
                    currency = "EUR",
                    description = null,
                ),
            )
            coEvery { tangemPayApi.getAllBankCredentials(AUTH_HEADER, PRODUCT_INSTANCE_ID, "all") } returns
                ApiResponse.Success(BankCredentialsListResponse(result = listOf(route)))

            // Act
            val actual = repository.getAllBankCredentials(USER_WALLET_ID, PRODUCT_INSTANCE_ID)

            // Assert
            val expected = BankCredentials.DepositFee(
                calculationType = FeeCalculationType.FIXED,
                amount = BigDecimal("1.00"),
                currency = "EUR",
            )
            assertThat(actual.getOrNull()?.single()?.depositFee).isEqualTo(expected)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no route to pay into WHEN getAllBankCredentials THEN error`(response: BankCredentialsListResponse) =
            runTest {
                // Arrange
                coEvery { tangemPayApi.getAllBankCredentials(AUTH_HEADER, PRODUCT_INSTANCE_ID, "all") } returns
                    ApiResponse.Success(response)

                // Act
                val actual = repository.getAllBankCredentials(USER_WALLET_ID, PRODUCT_INSTANCE_ID)

                // Assert
                assertThat(actual).isEqualTo(TangemPayApiError.UnknownWithoutCode.left())
            }

        @Test
        fun `GIVEN failing request WHEN getAllBankCredentials THEN api error`() = runTest {
            // Arrange
            coEvery { tangemPayApi.getAllBankCredentials(AUTH_HEADER, PRODUCT_INSTANCE_ID, "all") } returns
                ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<BankCredentialsListResponse>

            // Act
            val actual = repository.getAllBankCredentials(USER_WALLET_ID, PRODUCT_INSTANCE_ID)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.Unspecified.left())
        }

        private fun provideTestModels() = listOf(
            BankCredentialsListResponse(result = null),
            BankCredentialsListResponse(result = emptyList()),
            BankCredentialsListResponse(
                result = listOf(bankCredentialsResult(type = "onchain", rail = null, accountNumber = null)),
            ),
            BankCredentialsListResponse(
                result = listOf(bankCredentialsResult(type = "fiat", rail = "SPEI", accountNumber = null)),
            ),
            BankCredentialsListResponse(result = listOf(sepaResult(status = "PENDING", iban = null))),
            BankCredentialsListResponse(result = listOf(sepaResult(status = "CLOSED", iban = null))),
            BankCredentialsListResponse(
                result = listOf(sepaResult(status = "CLOSED", iban = "DE89370400440532013000")),
            ),
            BankCredentialsListResponse(result = listOf(sepaResult(status = "ACTIVE", iban = null))),
        )

        private fun sepaResult(status: String, iban: String?) =
            bankCredentialsResult(type = "sepa", rail = "SEPA", accountNumber = null).copy(status = status, iban = iban)

        private fun expectedCredentials(type: String, rail: String, accountNumber: String) =
            MockBankCredentials.bankCredentials(
                type = type,
                beneficiaryName = "",
                beneficiaryAddress = "",
                beneficiaryBankName = "",
                beneficiaryBankAddress = "",
                accountNumber = accountNumber,
                routingNumber = "",
                rail = rail,
            )

        private fun bankCredentialsResult(type: String, rail: String?, accountNumber: String?) =
            BankCredentialsResponse.Result(
                type = type,
                beneficiaryName = null,
                beneficiaryAddress = null,
                beneficiaryBankName = null,
                beneficiaryBankAddress = null,
                accountNumber = accountNumber,
                routingNumber = null,
                rail = rail,
                transferMessage = null,
                fee = null,
                depositFee = null,
                depositLimit = null,
                amountLimits = null,
                exchangeRate = null,
            )
    }

    private fun orderResponse(
        id: String,
        status: OrderResponse.Result.Status = OrderResponse.Result.Status.NEW,
    ) = OrderResponse(
        result = OrderResponse.Result(
            id = id,
            customerId = "customer",
            type = "CARD_ISSUE_VIRTUAL_RAIN_KYC_V2",
            status = status,
            step = null,
            data = OrderResponse.Result.Data(
                type = "CARD_ISSUE_VIRTUAL_RAIN_KYC_V2",
                specificationName = CAMPAIGN_SPECIFICATION,
                customerWalletAddress = WALLET_ADDRESS,
                embossName = null,
                productInstanceId = null,
                paymentAccountId = null,
                targetTariffPlanId = null,
                transactionHash = null,
            ),
            stepChangeCode = null,
            createdAt = null,
            updatedAt = null,
        ),
    )

    internal data class FeesAccountTypeModel(val product: TangemPayProduct, val expectedAccountType: String)


    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val PRODUCT = TangemPayProduct.PAYMENT_ACCOUNT
        const val AUTH_HEADER = "auth-header"
        const val ACCOUNT_TYPE = "PAYMENT_ACCOUNT"
        const val WALLET_ADDRESS = "0xabc"
        const val CAMPAIGN_KEY = "tpay_for_oxford"
        const val CAMPAIGN_SPECIFICATION = "SP_000009"
        const val REGULAR_SPECIFICATION = "SP_000004"
        val CAMPAIGN_REQUEST = CustomerOrderRequest.CardIssue(
            type = OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC_V2,
            specificationName = CAMPAIGN_SPECIFICATION,
            deeplinkValue = CAMPAIGN_KEY,
        )
        val REGULAR_REQUEST = CustomerOrderRequest.CardIssue(
            type = OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC,
            specificationName = REGULAR_SPECIFICATION,
        )
        const val STORED_ORDER_ID = "order_stored"
        const val NEW_ORDER_ID = "order_new"
        const val PAYMENT_ACCOUNT_ADDRESS = "0xpayment"
        const val IDEMPOTENCY_KEY = "6f1c9e2a-0b3d-4c5e-8a7b-9d0e1f2a3b4c"
        const val PRODUCT_INSTANCE_ID = "123e4567-e89b-12d3-a456-426614174000"
    }
}