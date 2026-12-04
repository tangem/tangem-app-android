package com.tangem.data.tangempay.repository

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.tangempay.analytics.TangemPayKycAnalyticsSender
import com.tangem.data.tangempay.analytics.TangemPayUserPropertiesSender
import com.tangem.data.tangempay.store.TangemPayCustomerSummaryStore
import com.tangem.data.tangempay.util.CustomerSummaryConverter
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.spend.datasource.tangempay.TangemPayApi
import com.tangem.spend.datasource.tangempay.models.response.CustomerSummaryResponse
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultCustomerSummaryRepositoryTest {

    private val tangemPayApi: TangemPayApi = mockk()
    private val requestHelper: TangemPayRequestPerformer = mockk()
    private val customerSummaryStore = TangemPayCustomerSummaryStore()
    private val userPropertiesSender: TangemPayUserPropertiesSender = mockk(relaxed = true)
    private val kycAnalyticsSender: TangemPayKycAnalyticsSender = mockk(relaxed = true)
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk {
        every { isEurEnabled } returns true
    }

    private val repository = DefaultCustomerSummaryRepository(
        tangemPayApi = tangemPayApi,
        requestHelper = requestHelper,
        customerSummaryStore = customerSummaryStore,
        userPropertiesSender = userPropertiesSender,
        customerSummaryConverter = CustomerSummaryConverter(moneyAccountFeatureToggles = moneyAccountFeatureToggles),
        kycAnalyticsSender = kycAnalyticsSender,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(tangemPayApi, requestHelper, userPropertiesSender, kycAnalyticsSender)
        customerSummaryStore.clear()

        coEvery {
            requestHelper.performRequest<Any>(userWalletId = any(), requestBlock = any())
        } coAnswers {
            val block = secondArg<suspend (String) -> ApiResponse<Any>>()
            when (val response = block(AUTH_HEADER)) {
                is ApiResponse.Success -> response.data.right()
                is ApiResponse.Error -> TangemPayApiError.Unspecified.left()
            }
        }
    }


    @Test
    fun `GIVEN summary returned WHEN fetch THEN converted summary returned`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) } returns
            ApiResponse.Success(CustomerSummaryResponse(result = customerSummaryResult()))
        val expected = CustomerSummary(
            customerId = "customer",
            customerStatus = CustomerSummary.CustomerStatus.ACTIVE,
            isHidden = false,
            kycStatus = CustomerSummary.KycStatus.APPROVED,
            paymentAccount = CustomerSummary.PaymentAccount(
                id = "payment-account",
                activation = CustomerSummary.PaymentAccount.Activation(
                    status = CustomerSummary.PaymentAccount.Activation.Status.COMPLETED,
                    step = null,
                    failureReason = null,
                ),
                cards = CustomerSummary.Cards(active = 1, frozen = 0, pending = 0),
            ),
            moneyAccountUsd = CustomerSummary.MoneyAccountUsd(
                id = null,
                activation = CustomerSummary.MoneyAccountUsd.Activation(
                    status = CustomerSummary.MoneyAccountUsd.Activation.Status.PROCESSING,
                    step = CustomerSummary.MoneyAccountUsd.Activation.Step.AWAITING_KYC,
                    failureReason = null,
                ),
            ),
            moneyAccountEur = CustomerSummary.MoneyAccountEur(
                id = null,
                orderId = null,
                activation = CustomerSummary.MoneyAccountEur.Activation(
                    status = CustomerSummary.MoneyAccountEur.Activation.Status.NOT_STARTED,
                    step = null,
                    failureReason = null,
                ),
            ),
        )

        // Act
        val actual = repository.fetch(USER_WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(expected.right())
        assertThat(repository.getFromCache(USER_WALLET_ID)).isEqualTo(expected)
    }

    @Test
    fun `GIVEN concurrent callers WHEN fetch THEN one request shared`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) } coAnswers {
            delay(1_000)
            ApiResponse.Success(CustomerSummaryResponse(result = customerSummaryResult()))
        }

        // Act
        val results = List(size = 2) { async { repository.fetch(USER_WALLET_ID) } }.awaitAll()

        // Assert
        assertThat(results[0].isRight()).isTrue()
        assertThat(results[1]).isEqualTo(results[0])
        coVerify(exactly = 1) { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) }
    }

    @Test
    fun `GIVEN concurrent callers WHEN fetch THEN user properties reported once from the fresh summary`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) } coAnswers {
            delay(1_000)
            ApiResponse.Success(CustomerSummaryResponse(result = customerSummaryResult()))
        }

        // Act
        val results = List(size = 2) { async { repository.fetch(USER_WALLET_ID) } }.awaitAll()

        // Assert
        val summary = results[0].getOrNull()
        assertThat(summary).isNotNull()
        verify(exactly = 1) { userPropertiesSender.onSummaryFetched(USER_WALLET_ID, summary!!) }
    }

    @Test
    fun `GIVEN concurrent callers WHEN fetch THEN kyc analytics reported once from the fresh summary`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) } coAnswers {
            delay(1_000)
            ApiResponse.Success(CustomerSummaryResponse(result = customerSummaryResult()))
        }

        // Act
        val results = List(size = 2) { async { repository.fetch(USER_WALLET_ID) } }.awaitAll()

        // Assert
        val summary = results[0].getOrNull()
        assertThat(summary).isNotNull()
        coVerify(exactly = 1) { kycAnalyticsSender.onSummaryFetched(USER_WALLET_ID, summary!!) }
    }

    @Test
    fun `GIVEN sequential callers WHEN fetch THEN each fetches`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) } returns
            ApiResponse.Success(CustomerSummaryResponse(result = customerSummaryResult()))

        // Act
        repository.fetch(USER_WALLET_ID)
        repository.fetch(USER_WALLET_ID)

        // Assert
        coVerify(exactly = 2) { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) }
    }

    @Test
    fun `GIVEN response without result WHEN fetch THEN error`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) } returns
            ApiResponse.Success(CustomerSummaryResponse(result = null))

        // Act
        val actual = repository.fetch(USER_WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.UnknownWithoutCode.left())
    }

    @Test
    fun `GIVEN failing request WHEN fetch THEN api error`() = runTest {
        // Arrange
        coEvery { tangemPayApi.getCustomerSummary(authHeader = AUTH_HEADER) } returns
            ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<CustomerSummaryResponse>

        // Act
        val actual = repository.fetch(USER_WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.Unspecified.left())
        assertThat(repository.getFromCache(USER_WALLET_ID)).isNull()
        coVerify(exactly = 0) { kycAnalyticsSender.onSummaryFetched(any(), any()) }
    }

    private fun customerSummaryResult() = CustomerSummaryResponse.Result(
        customerId = "customer",
        customerStatus = "ACTIVE",
        isHidden = false,
        kycStatus = "APPROVED",
        paymentAccount = CustomerSummaryResponse.PaymentAccount(
            id = "payment-account",
            activation = CustomerSummaryResponse.Activation(status = "COMPLETED", step = null, failureReason = null),
            cards = CustomerSummaryResponse.Cards(active = 1, frozen = 0, pending = 0),
        ),
        bankingAccount = CustomerSummaryResponse.BankingAccountUsd(
            id = null,
            activation = CustomerSummaryResponse.Activation(
                status = "PROCESSING",
                step = "AWAITING_KYC",
                failureReason = null,
            ),
        ),
        bankingAccountEur = CustomerSummaryResponse.BankingAccountEur(
            id = null,
            orderId = null,
            activation = CustomerSummaryResponse.Activation(status = "NOT_STARTED", step = null, failureReason = null),
        ),
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val AUTH_HEADER = "auth-header"
    }
}