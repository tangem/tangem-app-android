package com.tangem.data.tangempay.repository

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.model.PlasticCardOrder
import com.tangem.domain.tangempay.model.ShippingAddress
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.spend.datasource.tangempay.TangemPayApi
import com.tangem.spend.datasource.tangempay.models.request.AccountIssueWalletSignatureRequest
import com.tangem.spend.datasource.tangempay.models.request.OrderRequest
import com.tangem.spend.datasource.tangempay.models.response.AccountIssueWalletMessageResponse
import com.tangem.spend.datasource.tangempay.models.response.OrderResponse
import io.mockk.CapturingSlot
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultCustomerOrderRepositoryTest {

    private val tangemPayApi: TangemPayApi = mockk()
    private val requestHelper: TangemPayRequestPerformer = mockk()

    private val userWalletId = UserWalletId("011")

    private val repository = DefaultCustomerOrderRepository(tangemPayApi = tangemPayApi, requestHelper = requestHelper)

    @BeforeEach
    fun setUp() {
        clearMocks(tangemPayApi, requestHelper)

        coEvery {
            requestHelper.performRequest<Any>(userWalletId = any(), requestBlock = any())
        } coAnswers {
            val block = secondArg<suspend (String) -> ApiResponse<Any>>()
            when (val response = block(AUTH_HEADER)) {
                is ApiResponse.Success -> response.data.right()
                is ApiResponse.Error -> TangemPayApiError.Unspecified.left()
            }
        }
        coEvery { requestHelper.getCustomerWalletAddress(userWalletId) } returns WALLET_ADDRESS
        coEvery { tangemPayApi.createOrder(any(), any(), any()) } returns ApiResponse.Success(orderResponse())
    }

    @Test
    fun `GIVEN a created order WHEN createOrder THEN the order is returned`() = runTest {
        // Act
        val result = repository.createOrder(userWalletId, plasticIssueRequest(), IDEMPOTENCY_KEY)

        // Assert
        assertThat(result.getOrNull()?.id).isEqualTo(ORDER_ID)
    }

    @Test
    fun `GIVEN an idempotency key WHEN createOrder THEN it is passed to the idempotency header`() = runTest {
        // Act
        repository.createOrder(userWalletId, plasticIssueRequest(), IDEMPOTENCY_KEY)

        // Assert
        coVerify(exactly = 1) { tangemPayApi.createOrder(AUTH_HEADER, IDEMPOTENCY_KEY, any()) }
    }

    @Test
    fun `GIVEN a response without result WHEN createOrder THEN an error is returned`() = runTest {
        // Arrange
        coEvery { tangemPayApi.createOrder(any(), any(), any()) } returns
            ApiResponse.Success(OrderResponse(result = null))

        // Act
        val result = repository.createOrder(userWalletId, plasticIssueRequest(), IDEMPOTENCY_KEY)

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.UnknownWithoutCode)
    }

    @Test
    fun `GIVEN the wallet address is missing WHEN createOrder THEN an error is returned without a request`() = runTest {
        // Arrange
        coEvery {
            requestHelper.getCustomerWalletAddress(userWalletId)
        } throws IllegalStateException("Can not find customer address")

        // Act
        val result = repository.createOrder(userWalletId, plasticIssueRequest(), IDEMPOTENCY_KEY)

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.UnknownWithoutCode)
        coVerify(exactly = 0) { tangemPayApi.createOrder(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a reissue request WHEN createOrder THEN the body matches the reissue contract`() = runTest {
        // Arrange
        val body = captureCreateOrderBody()

        // Act
        repository.createOrder(
            userWalletId = userWalletId,
            request = CustomerOrderRequest.PlasticCardReissue(
                sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                order = plasticCardOrder(),
            ),
            idempotencyKey = IDEMPOTENCY_KEY,
        )

        // Assert
        assertThat(body.captured).isEqualTo(
            OrderRequest(
                data = OrderRequest.PlasticCardReissue(
                    customerWalletAddress = WALLET_ADDRESS,
                    sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                    embossName = "JOHNNY SILVERHAND",
                    shippingAddress = OrderRequest.ShippingAddress(
                        firstName = "Johnny",
                        lastName = "Silverhand",
                        line1 = "Crescent st. 24",
                        line2 = "Apt. 56",
                        city = "Night City",
                        region = "California",
                        postalCode = "90210",
                        phoneNumber = "+12345678901",
                    ),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN a deeplink value WHEN createOrder THEN it is sent next to the specification`() = runTest {
        // Arrange
        val body = captureCreateOrderBody()

        // Act
        repository.createOrder(
            userWalletId = userWalletId,
            request = CustomerOrderRequest.CardIssue(
                type = OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC_V2,
                specificationName = "SP_000009",
                deeplinkValue = "tpay_for_oxford",
            ),
            idempotencyKey = IDEMPOTENCY_KEY,
        )

        // Assert
        assertThat(body.captured).isEqualTo(
            OrderRequest(
                data = OrderRequest.VirtualCardIssueKycV2(
                    customerWalletAddress = WALLET_ADDRESS,
                    specificationName = "SP_000009",
                    deeplinkValue = "tpay_for_oxford",
                ),
            ),
        )
    }

    @Test
    fun `GIVEN card issue type without a create contract WHEN createOrder THEN error returned without a request`() =
        runTest {
            // Act
            val result = repository.createOrder(
                userWalletId = userWalletId,
                request = CustomerOrderRequest.CardIssue(type = OrderType.CARD_FREEZE, specificationName = SPEC_NAME),
                idempotencyKey = IDEMPOTENCY_KEY,
            )

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.Unspecified)
            coVerify(exactly = 0) { tangemPayApi.createOrder(any(), any(), any()) }
        }

    @Test
    fun `GIVEN backend returns a wallet message WHEN getAccountIssueWalletMessage THEN the message is returned`() =
        runTest {
            // Arrange
            coEvery { tangemPayApi.getAccountIssueWalletMessage(AUTH_HEADER, ORDER_ID) } returns
                ApiResponse.Success(AccountIssueWalletMessageResponse(AccountIssueWalletMessageResponse.Result(MESSAGE)))

            // Act
            val result = repository.getAccountIssueWalletMessage(userWalletId, ORDER_ID)

            // Assert
            assertThat(result).isEqualTo(MESSAGE.right())
        }

    @Test
    fun `GIVEN a signature without prefix WHEN submitAccountIssueWalletSignature THEN it is sent with 0x prefix`() =
        runTest {
            // Arrange
            coEvery {
                tangemPayApi.submitAccountIssueWalletSignature(any(), any(), any(), any())
            } returns ApiResponse.Success(Unit)

            // Act
            val result = repository.submitAccountIssueWalletSignature(
                userWalletId = userWalletId,
                orderId = ORDER_ID,
                message = MESSAGE,
                signature = "abcdef",
                idempotencyKey = IDEMPOTENCY_KEY,
            )

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            coVerify(exactly = 1) {
                tangemPayApi.submitAccountIssueWalletSignature(
                    authHeader = AUTH_HEADER,
                    idempotencyKey = IDEMPOTENCY_KEY,
                    orderId = ORDER_ID,
                    body = AccountIssueWalletSignatureRequest(message = MESSAGE, signature = "0xabcdef"),
                )
            }
        }

    private fun captureCreateOrderBody(): CapturingSlot<OrderRequest> {
        val body = slot<OrderRequest>()
        coEvery {
            tangemPayApi.createOrder(any(), any(), capture(body))
        } returns ApiResponse.Success(orderResponse())
        return body
    }

    private fun plasticIssueRequest() = CustomerOrderRequest.PlasticCardIssue(
        specificationName = SPEC_NAME,
        order = plasticCardOrder(),
    )

    private fun plasticCardOrder() = PlasticCardOrder(
        embossName = "JOHNNY SILVERHAND",
        shippingAddress = ShippingAddress(
            firstName = "Johnny",
            lastName = "Silverhand",
            region = "California",
            city = "Night City",
            line1 = "Crescent st. 24",
            line2 = "Apt. 56",
            postalCode = "90210",
            phone = "+12345678901",
        ),
    )

    private fun orderResponse() = OrderResponse(
        result = OrderResponse.Result(
            id = ORDER_ID,
            customerId = "customer",
            type = "CARD_ISSUE_PLASTIC_RAIN",
            status = OrderResponse.Result.Status.NEW,
            step = null,
            data = OrderResponse.Result.Data(
                type = "CARD_ISSUE_PLASTIC_RAIN",
                specificationName = SPEC_NAME,
                customerWalletAddress = WALLET_ADDRESS,
                embossName = "JOHNNY SILVERHAND",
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

    private companion object {
        const val AUTH_HEADER = "auth-header"
        const val SOURCE_PRODUCT_INSTANCE_ID = "pi_source_0001"
        const val WALLET_ADDRESS = "0xWALLET"
        const val SPEC_NAME = "SP_000010"
        const val ORDER_ID = "order-1"
        const val IDEMPOTENCY_KEY = "6f1c9e2a-0b3d-4c5e-8a7b-9d0e1f2a3b4c"
        const val MESSAGE = "MoonPay wallet ownership message"
    }
}