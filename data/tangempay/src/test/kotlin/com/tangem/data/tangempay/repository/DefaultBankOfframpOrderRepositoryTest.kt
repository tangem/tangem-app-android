package com.tangem.data.tangempay.repository

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.extensions.toHexString
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.tangempay.TEST_CLABE
import com.tangem.data.tangempay.speiBankAccountDetails
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderRequest
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderResult
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderState
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRoute
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpTransfer
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.OfframpEta
import com.tangem.domain.tangempay.model.bankofframp.OfframpFee
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.spend.datasource.tangempay.TangemPayApi
import com.tangem.spend.datasource.tangempay.models.request.BankOfframpPlaceOrderRequest
import com.tangem.spend.datasource.tangempay.models.request.BankOfframpQuoteRequest
import com.tangem.spend.datasource.tangempay.models.request.BankOfframpRouteRequest
import com.tangem.spend.datasource.tangempay.models.request.BankOfframpSignatureRequest
import com.tangem.spend.datasource.tangempay.models.request.BankOfframpTransferRequest
import com.tangem.spend.datasource.tangempay.models.response.BankOfframpOptionsResponse
import com.tangem.spend.datasource.tangempay.models.response.BankOfframpQuoteResponse
import com.tangem.spend.datasource.tangempay.models.response.BankOfframpRouteResponse
import com.tangem.spend.datasource.tangempay.models.response.BankOfframpTransferResponse
import com.tangem.spend.datasource.tangempay.models.response.OrderResponse
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.joda.time.DateTime
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource
import org.web3j.crypto.StructuredDataEncoder
import java.math.BigDecimal

@Suppress("UNCHECKED_CAST")
internal class DefaultBankOfframpOrderRepositoryTest {

    private val tangemPayApi: TangemPayApi = mockk()
    private val requestPerformer: TangemPayRequestPerformer = mockk()
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk()

    private val repository = DefaultBankOfframpOrderRepository(
        tangemPayApi = tangemPayApi,
        requestPerformer = requestPerformer,
        moneyAccountFeatureToggles = moneyAccountFeatureToggles,
    )

    private val savedRecipientRequest = orderRequest(BankOfframpRecipient.Saved(bankAccountId = "acc-1"))

    @BeforeEach
    fun setUp() {
        clearMocks(tangemPayApi, requestPerformer, moneyAccountFeatureToggles)
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true

        coEvery {
            requestPerformer.performRequest<Any>(userWalletId = any(), requestBlock = any())
        } coAnswers {
            val block = secondArg<suspend (String) -> ApiResponse<Any>>()
            when (val response = block(AUTH_HEADER)) {
                is ApiResponse.Success -> response.data.right()
                is ApiResponse.Error -> TangemPayApiError.Unspecified.left()
            }
        }
    }

    @Test
    fun `GIVEN saved recipient WHEN createOrder THEN the bank account id and the idempotency header sent`() = runTest {
        // Arrange
        val body = slot<BankOfframpPlaceOrderRequest>()
        coEvery {
            tangemPayApi.createBankOfframpOrder(AUTH_HEADER, KEY, capture(body))
        } returns ApiResponse.Success(orderResponse(bankAccountId = "acc-1"))

        // Act
        val actual = repository.createOrder(WALLET_ID, orderRequest(BankOfframpRecipient.Saved("acc-1")), KEY)

        // Assert
        assertThat(actual).isEqualTo(BankOfframpOrderResult(orderId = ORDER_ID, bankAccountId = "acc-1").right())
        assertThat(body.captured.data.bankAccountId).isEqualTo("acc-1")
        assertThat(body.captured.data.bankAccount).isNull()
        coVerify(exactly = 1) { tangemPayApi.createBankOfframpOrder(AUTH_HEADER, KEY, any()) }
    }

    @Test
    fun `GIVEN new recipient WHEN createOrder THEN the full details sent`() = runTest {
        // Arrange
        val body = slot<BankOfframpPlaceOrderRequest>()
        coEvery {
            tangemPayApi.createBankOfframpOrder(AUTH_HEADER, KEY, capture(body))
        } returns ApiResponse.Success(orderResponse(bankAccountId = "acc-new"))

        val request = orderRequest(BankOfframpRecipient.New(details()))

        // Act
        val actual = repository.createOrder(WALLET_ID, request, KEY)

        // Assert
        assertThat(actual).isEqualTo(BankOfframpOrderResult(orderId = ORDER_ID, bankAccountId = "acc-new").right())
        assertThat(body.captured).isEqualTo(expectedPlaceOrderRequest(request))
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = [" "])
    fun `GIVEN order without a bank account id WHEN createOrder THEN the result carries none`(bankAccountId: String?) =
        runTest {
            // Arrange
            coEvery { tangemPayApi.createBankOfframpOrder(AUTH_HEADER, KEY, any()) } returns
                ApiResponse.Success(orderResponse(bankAccountId = bankAccountId))

            // Act
            val actual = repository.createOrder(WALLET_ID, savedRecipientRequest, KEY)

            // Assert
            assertThat(actual).isEqualTo(BankOfframpOrderResult(orderId = ORDER_ID, bankAccountId = null).right())
        }

    @Test
    fun `GIVEN incomplete new recipient WHEN createOrder THEN validation error and nothing sent`() = runTest {
        // Act
        val actual = repository.createOrder(
            WALLET_ID,
            orderRequest(BankOfframpRecipient.New(details().copy(routingNumber = null))),
            KEY,
        )

        // Assert
        assertThat(actual).isEqualTo(BankOfframpError.Validation.left())
        coVerify(exactly = 0) { tangemPayApi.createBankOfframpOrder(any(), any(), any()) }
    }

    @Test
    fun `GIVEN api failure WHEN createOrder THEN unknown error returned`() = runTest {
        // Arrange
        coEvery { tangemPayApi.createBankOfframpOrder(AUTH_HEADER, KEY, any()) } returns
            ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<OrderResponse>

        // Act
        val actual = repository.createOrder(WALLET_ID, orderRequest(BankOfframpRecipient.Saved("acc-1")), KEY)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(BankOfframpError.Unknown::class.java)
    }

    @Test
    fun `GIVEN unsupported configuration WHEN createOrder THEN the unsupported configuration error returned`() =
        runTest {
            // Arrange
            coEvery { requestPerformer.performRequest<Any>(userWalletId = any(), requestBlock = any()) } returns
                TangemPayApiError.BankOfframpUnsupportedConfiguration.left()

            // Act
            val actual = repository.createOrder(WALLET_ID, orderRequest(BankOfframpRecipient.Saved("acc-1")), KEY)

            // Assert
            assertThat(actual).isEqualTo(BankOfframpError.UnsupportedConfiguration.left())
        }

    @Test
    fun `GIVEN order awaiting signature with a consistent hash WHEN getOrderState THEN awaiting signature returned`() =
        runTest {
            // Arrange
            coEvery { tangemPayApi.getOrder(AUTH_HEADER, ORDER_ID) } returns ApiResponse.Success(
                orderResponse(step = "AWAITING_SIGNATURE", withdrawData = withdrawData(hash = consistentHash())),
            )

            // Act
            val actual = repository.getOrderState(WALLET_ID, ORDER_ID, savedRecipientRequest)

            // Assert
            assertThat(actual).isEqualTo(BankOfframpOrderState.AwaitingSignature(consistentHash()).right())
        }

    @Test
    fun `GIVEN order awaiting signature with a mismatched hash WHEN getOrderState THEN failed returned`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getOrder(AUTH_HEADER, ORDER_ID) } returns ApiResponse.Success(
            orderResponse(step = "AWAITING_SIGNATURE", withdrawData = withdrawData(hash = "0xdeadbeef")),
        )

        // Act
        val actual = repository.getOrderState(WALLET_ID, ORDER_ID, savedRecipientRequest)

        // Assert
        assertThat(actual.getOrNull()).isInstanceOf(BankOfframpOrderState.Failed::class.java)
    }

    @Test
    fun `GIVEN order awaiting signature without withdraw data WHEN getOrderState THEN failed returned`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getOrder(AUTH_HEADER, ORDER_ID) } returns ApiResponse.Success(
            orderResponse(step = "AWAITING_SIGNATURE", withdrawData = null),
        )

        // Act
        val actual = repository.getOrderState(WALLET_ID, ORDER_ID, savedRecipientRequest)

        // Assert
        assertThat(actual.getOrNull()).isInstanceOf(BankOfframpOrderState.Failed::class.java)
    }

    @Test
    fun `GIVEN processing order WHEN getOrderState THEN processing with the parsed step`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getOrder(AUTH_HEADER, ORDER_ID) } returns ApiResponse.Success(
            orderResponse(step = "AWAITING_DEPOSIT"),
        )

        // Act
        val actual = repository.getOrderState(WALLET_ID, ORDER_ID, savedRecipientRequest)

        // Assert
        assertThat(actual).isEqualTo(BankOfframpOrderState.Processing(OrderStep.AWAITING_DEPOSIT).right())
    }

    @Test
    fun `GIVEN completed order WHEN getOrderState THEN completed returned`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getOrder(AUTH_HEADER, ORDER_ID) } returns ApiResponse.Success(
            orderResponse(status = OrderResponse.Result.Status.COMPLETED),
        )

        // Act
        val actual = repository.getOrderState(WALLET_ID, ORDER_ID, savedRecipientRequest)

        // Assert
        assertThat(actual).isEqualTo(BankOfframpOrderState.Completed.right())
    }

    @Test
    fun `GIVEN signature WHEN submitSignature THEN prefixed hex sent with the idempotency key`() = runTest {
        // Arrange
        val body = slot<BankOfframpSignatureRequest>()
        coEvery {
            tangemPayApi.submitBankOfframpSignature(AUTH_HEADER, KEY, ORDER_ID, capture(body))
        } returns ApiResponse.Success(Unit)

        // Act
        val actual = repository.submitSignature(WALLET_ID, ORDER_ID, "abc123", KEY)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        assertThat(body.captured).isEqualTo(BankOfframpSignatureRequest(signature = "0xabc123"))
    }

    @Test
    fun `GIVEN order id WHEN cancelOrder THEN the cancel endpoint called`() = runTest {
        // Arrange
        coEvery { tangemPayApi.cancelOrder(AUTH_HEADER, ORDER_ID) } returns ApiResponse.Success(Unit)

        // Act
        val actual = repository.cancelOrder(WALLET_ID, ORDER_ID)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 1) { tangemPayApi.cancelOrder(AUTH_HEADER, ORDER_ID) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CreateRoute {

        @Test
        fun `GIVEN saved recipient WHEN createRoute THEN its id and the key sent and the route returned`() =
            runTest {
                // Arrange
                val body = slot<BankOfframpRouteRequest>()
                coEvery {
                    tangemPayApi.createBankOfframpRoute(AUTH_HEADER, KEY, capture(body))
                } returns ApiResponse.Success(BankOfframpRouteResponse(result = routeResult()))

                // Act
                val actual = repository.createRoute(
                    userWalletId = WALLET_ID,
                    productInstanceId = PRODUCT_INSTANCE_ID,
                    rail = BankRail.ACH,
                    recipient = BankOfframpRecipient.Saved(bankAccountId = BANK_ACCOUNT_ID),
                    idempotencyKey = KEY,
                )

                // Assert
                assertThat(actual).isEqualTo(expectedRoute().right())
                assertThat(body.captured).isEqualTo(
                    BankOfframpRouteRequest(productInstanceId = PRODUCT_INSTANCE_ID, bankAccountId = BANK_ACCOUNT_ID),
                )
                coVerify(exactly = 1) { tangemPayApi.createBankOfframpRoute(AUTH_HEADER, KEY, any()) }
            }

        @Test
        fun `GIVEN new recipient WHEN createRoute THEN the full details sent with the picked rail`() = runTest {
            // Arrange
            val body = slot<BankOfframpRouteRequest>()
            coEvery {
                tangemPayApi.createBankOfframpRoute(AUTH_HEADER, KEY, capture(body))
            } returns ApiResponse.Success(BankOfframpRouteResponse(result = routeResult()))

            // Act
            repository.createRoute(
                userWalletId = WALLET_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                rail = BankRail.WIRE,
                recipient = BankOfframpRecipient.New(details().copy(rail = BankRail.ACH)),
                idempotencyKey = KEY,
            )

            // Assert
            assertThat(body.captured).isEqualTo(
                BankOfframpRouteRequest(productInstanceId = PRODUCT_INSTANCE_ID, bankAccount = expectedBankAccount()),
            )
        }

        @Test
        fun `GIVEN incomplete new recipient WHEN createRoute THEN validation error and nothing sent`() = runTest {
            // Act
            val actual = repository.createRoute(
                userWalletId = WALLET_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                rail = BankRail.WIRE,
                recipient = BankOfframpRecipient.New(details().copy(bankName = null)),
                idempotencyKey = KEY,
            )

            // Assert
            assertThat(actual).isEqualTo(BankOfframpError.Validation.left())
            coVerify(exactly = 0) { tangemPayApi.createBankOfframpRoute(any(), any(), any()) }
        }

        @ParameterizedTest
        @MethodSource("provideApiErrorModels")
        fun `GIVEN api error WHEN createRoute THEN the bank off-ramp error returned`(model: ApiErrorModel) = runTest {
            // Arrange
            coEvery {
                requestPerformer.performRequest<Any>(userWalletId = any(), requestBlock = any())
            } returns model.apiError.left()

            // Act
            val actual = createSavedRecipientRoute()

            // Assert
            assertThat(actual.mapLeft(::withoutCause)).isEqualTo(model.expected.left())
        }

        @Test
        fun `GIVEN MXN off and the region code WHEN createRoute THEN unknown error keeping the code`() = runTest {
            // Arrange
            every { moneyAccountFeatureToggles.isMxnEnabled } returns false
            coEvery {
                requestPerformer.performRequest<Any>(userWalletId = any(), requestBlock = any())
            } returns TangemPayApiError.BankOfframpRegionUnsupported.left()

            // Act
            val actual = createSavedRecipientRoute()

            // Assert
            val expected = BankOfframpError.Unknown(
                cause = null,
                isOutcomeUnknown = false,
                errorCode = TangemPayApiError.BankOfframpRegionUnsupported.errorCode,
            )
            assertThat(actual.mapLeft(::withoutCause)).isEqualTo(expected.left())
        }

        @ParameterizedTest
        @MethodSource("provideUnusableResponses")
        fun `GIVEN response without a usable route WHEN createRoute THEN unknown error`(
            response: BankOfframpRouteResponse,
        ) = runTest {
            // Arrange
            coEvery { tangemPayApi.createBankOfframpRoute(AUTH_HEADER, KEY, any()) } returns
                ApiResponse.Success(response)

            // Act
            val actual = createSavedRecipientRoute()

            // Assert
            assertThat(actual.mapLeft(::withoutCause))
                .isEqualTo(BankOfframpError.Unknown(cause = null, isOutcomeUnknown = false).left())
        }

        @ParameterizedTest
        @MethodSource("provideAcceptedBankAccounts")
        fun `GIVEN route for the requested recipient WHEN createRoute THEN the route returned`(
            model: AcceptedBankAccountModel,
        ) = runTest {
            // Arrange
            coEvery { tangemPayApi.createBankOfframpRoute(AUTH_HEADER, KEY, any()) } returns ApiResponse.Success(
                BankOfframpRouteResponse(result = routeResult().copy(bankAccountId = model.returnedBankAccountId)),
            )

            // Act
            val actual = repository.createRoute(
                userWalletId = WALLET_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                rail = BankRail.WIRE,
                recipient = model.recipient,
                idempotencyKey = KEY,
            )

            // Assert
            assertThat(actual).isEqualTo(expectedRoute(bankAccountId = model.returnedBankAccountId).right())
        }

        private suspend fun createSavedRecipientRoute() = repository.createRoute(
            userWalletId = WALLET_ID,
            productInstanceId = PRODUCT_INSTANCE_ID,
            rail = BankRail.ACH,
            recipient = BankOfframpRecipient.Saved(bankAccountId = BANK_ACCOUNT_ID),
            idempotencyKey = KEY,
        )

        private fun provideApiErrorModels() = accountOfframpApiErrorModels()

        private fun provideAcceptedBankAccounts() = listOf(
            AcceptedBankAccountModel(
                recipient = BankOfframpRecipient.Saved(bankAccountId = BANK_ACCOUNT_ID),
                returnedBankAccountId = BANK_ACCOUNT_ID.uppercase(),
            ),
            AcceptedBankAccountModel(
                recipient = BankOfframpRecipient.New(details()),
                returnedBankAccountId = OTHER_BANK_ACCOUNT_ID,
            ),
        )

        private fun provideUnusableResponses() = listOf(
            BankOfframpRouteResponse(result = routeResult().copy(bankAccountId = OTHER_BANK_ACCOUNT_ID)),
            BankOfframpRouteResponse(result = null),
            BankOfframpRouteResponse(result = routeResult().copy(depositAddress = null)),
            BankOfframpRouteResponse(result = routeResult().copy(depositAddress = " ")),
            BankOfframpRouteResponse(result = routeResult().copy(fee = null)),
            BankOfframpRouteResponse(result = routeResult().copy(fee = routeFee().copy(amount = null))),
            BankOfframpRouteResponse(result = routeResult().copy(eta = null)),
            BankOfframpRouteResponse(result = routeResult().copy(eta = routeEta().copy(maxDays = null))),
            BankOfframpRouteResponse(result = routeResult().copy(bankAccountId = null)),
        )

        private fun expectedRoute(bankAccountId: String = BANK_ACCOUNT_ID) = BankOfframpRoute(
            depositAddress = DEPOSIT_ADDRESS,
            fee = OfframpFee(
                name = "ACH",
                calculationType = FeeCalculationType.FIXED,
                amount = BigDecimal("1.50"),
                currency = "USD",
                description = "ACH offramp fee",
            ),
            eta = OfframpEta(minDays = 1, maxDays = 3),
            bankAccountId = bankAccountId,
        )

        private fun routeResult() = BankOfframpRouteResponse.Result(
            depositAddress = DEPOSIT_ADDRESS,
            fee = routeFee(),
            eta = routeEta(),
            bankAccountId = BANK_ACCOUNT_ID,
        )

        private fun routeFee() = BankOfframpOptionsResponse.Fee(
            name = "ACH",
            calculationType = "FIXED",
            amount = BigDecimal("1.50"),
            fixedAmount = null,
            currency = "USD",
            description = "ACH offramp fee",
        )

        private fun routeEta() = BankOfframpOptionsResponse.Eta(minDays = 1, maxDays = 3)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CreateQuote {

        @Test
        fun `GIVEN saved recipient WHEN createQuote THEN amount, id and key sent and the quote returned`() = runTest {
            // Arrange
            val body = slot<BankOfframpQuoteRequest>()
            coEvery { tangemPayApi.createBankOfframpQuote(AUTH_HEADER, KEY, capture(body)) } returns
                ApiResponse.Success(BankOfframpQuoteResponse(result = quoteResult()))

            // Act
            val actual = createSavedRecipientQuote()

            // Assert
            assertThat(actual).isEqualTo(expectedQuote().right())
            assertThat(body.captured).isEqualTo(
                BankOfframpQuoteRequest(
                    productInstanceId = PRODUCT_INSTANCE_ID,
                    amount = BigDecimal("100.00"),
                    bankAccountId = BANK_ACCOUNT_ID,
                ),
            )
        }

        @Test
        fun `GIVEN quote without a fee amount WHEN createQuote THEN the quote returned with a null fee amount`() =
            runTest {
                // Arrange
                coEvery { tangemPayApi.createBankOfframpQuote(AUTH_HEADER, KEY, any()) } returns
                    ApiResponse.Success(BankOfframpQuoteResponse(result = quoteResult().copy(feeAmount = null)))

                // Act
                val actual = createSavedRecipientQuote()

                // Assert
                assertThat(actual).isEqualTo(expectedQuote().copy(feeAmount = null).right())
            }

        @Test
        fun `GIVEN new SPEI recipient WHEN createQuote THEN the SPEI details sent`() = runTest {
            // Arrange
            val body = slot<BankOfframpQuoteRequest>()
            coEvery { tangemPayApi.createBankOfframpQuote(AUTH_HEADER, KEY, capture(body)) } returns
                ApiResponse.Success(BankOfframpQuoteResponse(result = quoteResult()))

            // Act
            repository.createQuote(
                userWalletId = WALLET_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                amount = BigDecimal("100"),
                recipient = BankOfframpRecipient.New(speiBankAccountDetails()),
                idempotencyKey = KEY,
            )

            // Assert
            assertThat(body.captured).isEqualTo(
                BankOfframpQuoteRequest(
                    productInstanceId = PRODUCT_INSTANCE_ID,
                    amount = BigDecimal("100.00"),
                    bankAccount = BankOfframpPlaceOrderRequest.BankAccount(
                        details = BankOfframpPlaceOrderRequest.Details(
                            currency = "MXN",
                            rail = "SPEI",
                            isThirdParty = false,
                            beneficiary = BankOfframpPlaceOrderRequest.Beneficiary(
                                type = "INDIVIDUAL",
                                firstName = "Maria",
                                lastName = "Lopez",
                            ),
                            accountNumber = TEST_CLABE,
                        ),
                    ),
                ),
            )
        }

        @ParameterizedTest
        @MethodSource("provideInvalidRequests")
        fun `GIVEN invalid amount or CLABE WHEN createQuote THEN validation error and nothing sent`(
            model: InvalidQuoteModel,
        ) = runTest {
            // Act
            val actual = repository.createQuote(
                userWalletId = WALLET_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                amount = model.amount,
                recipient = model.recipient,
                idempotencyKey = KEY,
            )

            // Assert
            assertThat(actual).isEqualTo(BankOfframpError.Validation.left())
            coVerify(exactly = 0) { tangemPayApi.createBankOfframpQuote(any(), any(), any()) }
        }

        @ParameterizedTest
        @MethodSource("provideApiErrorModels")
        fun `GIVEN api error WHEN createQuote THEN the bank off-ramp error returned`(model: ApiErrorModel) = runTest {
            // Arrange
            coEvery {
                requestPerformer.performRequest<Any>(userWalletId = any(), requestBlock = any())
            } returns model.apiError.left()

            // Act
            val actual = createSavedRecipientQuote()

            // Assert
            assertThat(actual.mapLeft(::withoutCause)).isEqualTo(model.expected.left())
        }

        @ParameterizedTest
        @MethodSource("provideUnusableResponses")
        fun `GIVEN response without a usable quote WHEN createQuote THEN unknown error`(
            response: BankOfframpQuoteResponse,
        ) = runTest {
            // Arrange
            coEvery { tangemPayApi.createBankOfframpQuote(AUTH_HEADER, KEY, any()) } returns
                ApiResponse.Success(response)

            // Act
            val actual = createSavedRecipientQuote()

            // Assert
            assertThat(actual.mapLeft(::withoutCause))
                .isEqualTo(BankOfframpError.Unknown(cause = null, isOutcomeUnknown = false).left())
        }

        @ParameterizedTest
        @MethodSource("provideAcceptedBankAccounts")
        fun `GIVEN quote for the requested recipient WHEN createQuote THEN the quote returned`(
            model: AcceptedBankAccountModel,
        ) = runTest {
            // Arrange
            coEvery { tangemPayApi.createBankOfframpQuote(AUTH_HEADER, KEY, any()) } returns ApiResponse.Success(
                BankOfframpQuoteResponse(result = quoteResult().copy(bankAccountId = model.returnedBankAccountId)),
            )

            // Act
            val actual = repository.createQuote(
                userWalletId = WALLET_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                amount = BigDecimal("100"),
                recipient = model.recipient,
                idempotencyKey = KEY,
            )

            // Assert
            assertThat(actual).isEqualTo(expectedQuote().copy(bankAccountId = model.returnedBankAccountId).right())
        }

        private suspend fun createSavedRecipientQuote() = repository.createQuote(
            userWalletId = WALLET_ID,
            productInstanceId = PRODUCT_INSTANCE_ID,
            amount = BigDecimal("100"),
            recipient = BankOfframpRecipient.Saved(bankAccountId = BANK_ACCOUNT_ID),
            idempotencyKey = KEY,
        )

        private fun provideAcceptedBankAccounts() = listOf(
            AcceptedBankAccountModel(
                recipient = BankOfframpRecipient.Saved(bankAccountId = BANK_ACCOUNT_ID),
                returnedBankAccountId = BANK_ACCOUNT_ID.uppercase(),
            ),
            AcceptedBankAccountModel(
                recipient = BankOfframpRecipient.New(speiBankAccountDetails()),
                returnedBankAccountId = OTHER_BANK_ACCOUNT_ID,
            ),
        )

        private fun provideInvalidRequests() = listOf(
            InvalidQuoteModel(amount = BigDecimal.ZERO),
            InvalidQuoteModel(amount = BigDecimal("-1")),
            InvalidQuoteModel(amount = BigDecimal("10.005")),
            InvalidQuoteModel(
                amount = BigDecimal("100"),
                recipient = BankOfframpRecipient.New(
                    speiBankAccountDetails().copy(accountNumber = "00201007777777777"),
                ),
            ),
        )

        private fun provideApiErrorModels() = accountOfframpApiErrorModels()

        private fun provideUnusableResponses() = listOf(
            BankOfframpQuoteResponse(result = quoteResult().copy(bankAccountId = OTHER_BANK_ACCOUNT_ID)),
            BankOfframpQuoteResponse(result = null),
            BankOfframpQuoteResponse(result = quoteResult().copy(quoteId = " ")),
            BankOfframpQuoteResponse(result = quoteResult().copy(bankAccountId = null)),
            BankOfframpQuoteResponse(result = quoteResult().copy(sourceAmount = null)),
            BankOfframpQuoteResponse(result = quoteResult().copy(destinationAmount = null)),
            BankOfframpQuoteResponse(result = quoteResult().copy(destinationCurrency = null)),
            BankOfframpQuoteResponse(result = quoteResult().copy(exchangeRate = null)),
            BankOfframpQuoteResponse(result = quoteResult().copy(expiresAt = "in fifteen minutes")),
            BankOfframpQuoteResponse(result = quoteResult().copy(fee = null)),
            BankOfframpQuoteResponse(result = quoteResult().copy(eta = null)),
        )

        private fun expectedQuote() = BankOfframpQuote(
            quoteId = QUOTE_ID,
            bankAccountId = BANK_ACCOUNT_ID,
            feeAmount = BigDecimal("1.00"),
            sourceAmount = BigDecimal("101.00"),
            destinationAmount = BigDecimal("1725.00"),
            destinationCurrency = "MXN",
            exchangeRate = BigDecimal("17.25"),
            fee = OfframpFee(
                name = "SPEI",
                calculationType = FeeCalculationType.PERCENTAGE,
                amount = BigDecimal("1"),
                currency = "USD",
                description = "SPEI offramp fee",
            ),
            eta = OfframpEta(minDays = 0, maxDays = 0),
            expiresAt = DateTime.parse(EXPIRES_AT),
        )

        private fun quoteResult() = BankOfframpQuoteResponse.Result(
            quoteId = QUOTE_ID,
            bankAccountId = BANK_ACCOUNT_ID,
            feeAmount = BigDecimal("1.00"),
            sourceAmount = BigDecimal("101.00"),
            destinationCurrency = "MXN",
            destinationAmount = BigDecimal("1725.00"),
            exchangeRate = BigDecimal("17.25"),
            expiresAt = EXPIRES_AT,
            fee = BankOfframpOptionsResponse.Fee(
                name = "SPEI",
                calculationType = "PERCENTAGE",
                amount = BigDecimal("1"),
                fixedAmount = null,
                currency = "USD",
                description = "SPEI offramp fee",
            ),
            eta = BankOfframpOptionsResponse.Eta(minDays = 0, maxDays = 0),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CreateTransfer {

        @Test
        fun `GIVEN quote id WHEN createTransfer THEN the quote id sent and the transfer returned`() = runTest {
            // Arrange
            coEvery {
                tangemPayApi.createBankOfframpTransfer(AUTH_HEADER, BankOfframpTransferRequest(quoteId = QUOTE_ID))
            } returns ApiResponse.Success(BankOfframpTransferResponse(result = transferResult()))

            // Act
            val actual = repository.createTransfer(userWalletId = WALLET_ID, quoteId = QUOTE_ID)

            // Assert
            assertThat(actual).isEqualTo(
                BankOfframpTransfer(
                    transferId = TRANSFER_ID,
                    depositAddress = DEPOSIT_ADDRESS,
                    sourceAmount = BigDecimal("101.00"),
                    destinationAmount = BigDecimal("1725.00"),
                    expiresAt = DateTime.parse(EXPIRES_AT),
                ).right(),
            )
        }

        @ParameterizedTest
        @MethodSource("provideApiErrorModels")
        fun `GIVEN api error WHEN createTransfer THEN the bank off-ramp error returned`(model: ApiErrorModel) =
            runTest {
                // Arrange
                coEvery {
                    requestPerformer.performRequest<Any>(userWalletId = any(), requestBlock = any())
                } returns model.apiError.left()

                // Act
                val actual = repository.createTransfer(userWalletId = WALLET_ID, quoteId = QUOTE_ID)

                // Assert
                assertThat(actual.mapLeft(::withoutCause)).isEqualTo(model.expected.left())
            }

        @ParameterizedTest
        @MethodSource("provideUnusableResponses")
        fun `GIVEN response without a usable transfer WHEN createTransfer THEN unknown error`(
            response: BankOfframpTransferResponse,
        ) = runTest {
            // Arrange
            coEvery { tangemPayApi.createBankOfframpTransfer(AUTH_HEADER, any()) } returns
                ApiResponse.Success(response)

            // Act
            val actual = repository.createTransfer(userWalletId = WALLET_ID, quoteId = QUOTE_ID)

            // Assert
            assertThat(actual.mapLeft(::withoutCause))
                .isEqualTo(BankOfframpError.Unknown(cause = null, isOutcomeUnknown = false).left())
        }

        private fun provideApiErrorModels() = accountOfframpApiErrorModels().map { model ->
            if (model.apiError == TangemPayApiError.NotFound) {
                model.copy(
                    expected = BankOfframpError.Unknown(
                        cause = null,
                        isOutcomeUnknown = false,
                        errorCode = TangemPayApiError.NotFound.errorCode,
                    ),
                )
            } else {
                model
            }
        }

        private fun provideUnusableResponses() = listOf(
            BankOfframpTransferResponse(result = null),
            BankOfframpTransferResponse(result = transferResult().copy(transferId = null)),
            BankOfframpTransferResponse(result = transferResult().copy(depositAddress = " ")),
            BankOfframpTransferResponse(result = transferResult().copy(sourceAmount = null)),
            BankOfframpTransferResponse(result = transferResult().copy(destinationAmount = null)),
            BankOfframpTransferResponse(result = transferResult().copy(expiresAt = null)),
            BankOfframpTransferResponse(result = transferResult().copy(expiresAt = "tomorrow")),
        )

        private fun transferResult() = BankOfframpTransferResponse.Result(
            transferId = TRANSFER_ID,
            depositAddress = DEPOSIT_ADDRESS,
            sourceAmount = BigDecimal("101.00"),
            destinationAmount = BigDecimal("1725.00"),
            expiresAt = EXPIRES_AT,
        )
    }

    data class ApiErrorModel(val apiError: TangemPayApiError, val expected: BankOfframpError)

    data class InvalidQuoteModel(
        val amount: BigDecimal,
        val recipient: BankOfframpRecipient = BankOfframpRecipient.Saved(bankAccountId = "acc-1"),
    )

    data class AcceptedBankAccountModel(val recipient: BankOfframpRecipient, val returnedBankAccountId: String)

    private fun withoutCause(error: BankOfframpError): BankOfframpError {
        return if (error is BankOfframpError.Unknown) error.copy(cause = null) else error
    }

    private fun accountOfframpApiErrorModels() = listOf(
        ApiErrorModel(
            apiError = TangemPayApiError.BankOfframpUnsupportedConfiguration,
            expected = BankOfframpError.UnsupportedConfiguration,
        ),
        ApiErrorModel(
            apiError = TangemPayApiError.Unknown(errorCode = 104_120_100),
            expected = BankOfframpError.Unavailable(errorCode = 104_120_100),
        ),
        ApiErrorModel(
            apiError = TangemPayApiError.NotFound,
            expected = BankOfframpError.Unavailable(errorCode = TangemPayApiError.NotFound.errorCode),
        ),
        ApiErrorModel(
            apiError = TangemPayApiError.BankOfframpRegionUnsupported,
            expected = BankOfframpError.SenderRegionUnsupported,
        ),
        ApiErrorModel(
            apiError = TangemPayApiError.BankOfframpQuoteExpired,
            expected = BankOfframpError.QuoteExpired,
        ),
        ApiErrorModel(
            apiError = TangemPayApiError.Unknown(errorCode = 104_130_100),
            expected = BankOfframpError.BadRequest,
        ),
        ApiErrorModel(
            apiError = TangemPayApiError.ServerUnavailable,
            expected = BankOfframpError.Unknown(
                cause = null,
                isOutcomeUnknown = true,
                errorCode = TangemPayApiError.ServerUnavailable.errorCode,
            ),
        ),
        ApiErrorModel(
            apiError = TangemPayApiError.UnknownWithoutCode,
            expected = BankOfframpError.Unknown(
                cause = null,
                isOutcomeUnknown = true,
                errorCode = TangemPayApiError.UnknownWithoutCode.errorCode,
            ),
        ),
    )

    private fun consistentHash(): String = "0x" + StructuredDataEncoder(STRUCTURED_DATA)
        .hashStructuredData()
        .toHexString()

    private fun withdrawData(hash: String) = OrderResponse.Result.Data.WithdrawData(
        hash = hash,
        salt = "0x01",
        senderAddress = "0xSENDER",
        structuredData = STRUCTURED_DATA,
    )

    private fun orderResponse(
        status: OrderResponse.Result.Status = OrderResponse.Result.Status.PROCESSING,
        step: String? = null,
        bankAccountId: String? = null,
        withdrawData: OrderResponse.Result.Data.WithdrawData? = null,
    ) = OrderResponse(
        result = OrderResponse.Result(
            id = ORDER_ID,
            customerId = "customer-1",
            type = "BANK_OFFRAMP_RAIN",
            status = status,
            step = step,
            data = OrderResponse.Result.Data(
                type = "BANK_OFFRAMP_RAIN",
                specificationName = null,
                customerWalletAddress = null,
                embossName = null,
                productInstanceId = null,
                paymentAccountId = null,
                targetTariffPlanId = null,
                transactionHash = null,
                bankAccountId = bankAccountId,
                withdrawData = withdrawData,
            ),
            stepChangeCode = null,
            createdAt = null,
            updatedAt = null,
        ),
    )

    private fun orderRequest(recipient: BankOfframpRecipient) = BankOfframpOrderRequest(
        amountInCents = 10_000L,
        chainId = 137L,
        tokenContractAddress = "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359",
        tokenDecimals = 6,
        rail = BankRail.WIRE,
        recipient = recipient,
    )

    private fun details() = BankAccountDetails(
        currency = "USD",
        rail = BankRail.WIRE,
        isThirdParty = false,
        beneficiary = Beneficiary.Individual(firstName = "John", lastName = "Doe"),
        beneficiaryAddress = address(),
        bankName = "Chase Bank",
        bankAddress = address(),
        accountNumber = "1234567890",
        routingNumber = "021000021",
        accountType = BankAccountType.SAVINGS,
    )

    private fun expectedPlaceOrderRequest(request: BankOfframpOrderRequest) = BankOfframpPlaceOrderRequest(
        data = BankOfframpPlaceOrderRequest.Data(
            chainId = request.chainId,
            amountInCents = request.amountInCents,
            tokenContractAddress = request.tokenContractAddress,
            bankAccount = expectedBankAccount(),
        ),
    )

    private fun expectedBankAccount() = BankOfframpPlaceOrderRequest.BankAccount(
        details = BankOfframpPlaceOrderRequest.Details(
            currency = "USD",
            rail = "WIRE",
            isThirdParty = false,
            beneficiary = BankOfframpPlaceOrderRequest.Beneficiary(
                type = "INDIVIDUAL",
                firstName = "John",
                lastName = "Doe",
            ),
            beneficiaryAddress = expectedAddress(),
            bankName = "Chase Bank",
            bankAddress = expectedAddress(),
            accountNumber = "1234567890",
            routingNumber = "021000021",
            bankAccountType = "SAVINGS",
        ),
    )

    private fun expectedAddress() = BankOfframpPlaceOrderRequest.Address(
        line1 = "123 Main St",
        city = "New York",
        region = "NY",
        postalCode = "10001",
        countryCode = "US",
    )

    private fun address() = PostalAddress(
        line1 = "123 Main St",
        line2 = null,
        city = "New York",
        region = "NY",
        postalCode = "10001",
        countryCode = "US",
    )

    private companion object {
        val WALLET_ID = UserWalletId("0123456789abcdef")
        const val AUTH_HEADER = "Bearer token"
        const val KEY = "idempotency-key"
        const val ORDER_ID = "order-1"
        const val PRODUCT_INSTANCE_ID = "123e4567-e89b-12d3-a456-426614174000"
        const val BANK_ACCOUNT_ID = "7b0f7d70-ec8f-4d4d-b3f1-41f52b6f4d10"
        const val OTHER_BANK_ACCOUNT_ID = "c2a9e4f1-3b6d-4e8a-9f0c-5d7b1a3e6c24"
        const val DEPOSIT_ADDRESS = "0x1234567890abcdef1234567890abcdef12345678"
        const val QUOTE_ID = "0d1f3b5a-7c9e-4b2d-8f6a-1e3c5b7d9f0a"
        const val TRANSFER_ID = "9e8d7c6b-5a4f-4e3d-2c1b-0a9f8e7d6c5b"
        const val EXPIRES_AT = "2026-11-02T12:15:00Z"

        val STRUCTURED_DATA = """
            {
              "types": {
                "EIP712Domain": [
                  {"name": "name", "type": "string"},
                  {"name": "chainId", "type": "uint256"}
                ],
                "Withdraw": [
                  {"name": "asset", "type": "address"},
                  {"name": "recipient", "type": "address"},
                  {"name": "amount", "type": "uint256"}
                ]
              },
              "primaryType": "Withdraw",
              "domain": {"name": "Collateral", "chainId": 137},
              "message": {
                "asset": "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359",
                "recipient": "0x059dbd5f24a000d28f83268db1c85c9c3ab6a123",
                "amount": "100000000"
              }
            }
        """.trimIndent()
    }
}