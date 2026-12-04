package com.tangem.data.tangempay.analytics

import androidx.datastore.preferences.core.emptyPreferences
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.data.tangempay.store.DefaultTangemPayKycStore
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.repository.TangemPayKycStore
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.IOException

internal class TangemPayKycAnalyticsSenderTest {

    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val kycStoreMock: TangemPayKycStore = mockk(relaxed = true)
    private val kycStore = DefaultTangemPayKycStore(
        prefs = createAppPreferencesStore(
            dispatchers = TestingCoroutineDispatcherProvider(),
            preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
        ),
        spendPreferencesKeys = SpendPreferencesKeys(),
    )

    private val sender = TangemPayKycAnalyticsSender(analytics = analytics, kycStore = kycStore)
    private val senderWithStoreMock = TangemPayKycAnalyticsSender(analytics = analytics, kycStore = kycStoreMock)

    @BeforeEach
    fun setUp() {
        clearMocks(analytics, kycStoreMock)
    }

    @Nested
    inner class OnSummaryFetched {

        @Test
        fun `GIVEN declined summary for the first time WHEN onSummaryFetched THEN kyc rejected sent`() = runTest {
            // Act
            sender.onSummaryFetched(USER_WALLET_ID, customerSummary(kycStatus = CustomerSummary.KycStatus.DECLINED))

            // Assert
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
        }

        @Test
        fun `GIVEN rejection already reported WHEN onSummaryFetched returns declined again THEN not sent again`() =
            runTest {
                // Arrange
                val summary = customerSummary(kycStatus = CustomerSummary.KycStatus.DECLINED)

                // Act
                repeat(times = 2) { sender.onSummaryFetched(USER_WALLET_ID, summary) }

                // Assert
                verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN declined then in progress WHEN onSummaryFetched returns declined again THEN sent twice`() =
            runTest {
                // Arrange
                val statuses = listOf(
                    CustomerSummary.KycStatus.DECLINED,
                    CustomerSummary.KycStatus.IN_PROGRESS,
                    CustomerSummary.KycStatus.DECLINED,
                )

                // Act
                statuses.forEach { sender.onSummaryFetched(USER_WALLET_ID, customerSummary(kycStatus = it)) }

                // Assert
                verify(exactly = 2) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN rejection reported WHEN onSummaryFetched returns unknown then declined THEN not sent again`() =
            runTest {
                // Arrange
                val statuses = listOf(
                    CustomerSummary.KycStatus.DECLINED,
                    CustomerSummary.KycStatus.UNKNOWN,
                    CustomerSummary.KycStatus.DECLINED,
                )

                // Act
                statuses.forEach { sender.onSummaryFetched(USER_WALLET_ID, customerSummary(kycStatus = it)) }

                // Assert
                verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN approved summary WHEN onSummaryFetched THEN no kyc event sent`() = runTest {
            // Act
            sender.onSummaryFetched(USER_WALLET_ID, customerSummary(kycStatus = CustomerSummary.KycStatus.APPROVED))

            // Assert
            verify(exactly = 0) { analytics.send(any()) }
        }

        @Test
        fun `GIVEN kyc store fails WHEN onSummaryFetched returns declined THEN not sent`() = runTest {
            // Arrange
            coEvery { kycStoreMock.getAndSetKycStatus(any(), any()) } throws IOException("disk")

            // Act
            senderWithStoreMock.onSummaryFetched(
                userWalletId = USER_WALLET_ID,
                summary = customerSummary(kycStatus = CustomerSummary.KycStatus.DECLINED),
            )

            // Assert
            verify(exactly = 0) { analytics.send(any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SummaryKycStatusMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN summary kyc status WHEN onSummaryFetched THEN mapped status remembered`(model: MappingModel) =
            runTest {
                // Act
                senderWithStoreMock.onSummaryFetched(USER_WALLET_ID, customerSummary(kycStatus = model.summaryStatus))

                // Assert
                val expected = model.expected
                if (expected == null) {
                    coVerify(exactly = 0) { kycStoreMock.getAndSetKycStatus(any(), any()) }
                } else {
                    coVerify(exactly = 1) { kycStoreMock.getAndSetKycStatus(USER_WALLET_ID, expected) }
                }
            }

        private fun provideTestModels() = listOf(
            MappingModel(summaryStatus = CustomerSummary.KycStatus.REQUIRED, expected = KycStatus.REQUIRED),
            MappingModel(summaryStatus = CustomerSummary.KycStatus.IN_PROGRESS, expected = KycStatus.PENDING),
            MappingModel(summaryStatus = CustomerSummary.KycStatus.APPROVED, expected = KycStatus.APPROVED),
            MappingModel(summaryStatus = CustomerSummary.KycStatus.DECLINED, expected = KycStatus.REJECTED),
            MappingModel(summaryStatus = CustomerSummary.KycStatus.UNKNOWN, expected = null),
        )
    }

    @Nested
    inner class SharedWithCustomerInfo {

        @Test
        fun `GIVEN rejection reported from summary WHEN customer info returns rejected THEN not sent again`() =
            runTest {
                // Arrange
                sender.onSummaryFetched(USER_WALLET_ID, customerSummary(kycStatus = CustomerSummary.KycStatus.DECLINED))

                // Act
                sender.onCustomerInfoFetched(USER_WALLET_ID, KycStatus.REJECTED)

                // Assert
                verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN rejection reported from customer info WHEN summary returns declined THEN not sent again`() =
            runTest {
                // Arrange
                sender.onCustomerInfoFetched(USER_WALLET_ID, KycStatus.REJECTED)

                // Act
                sender.onSummaryFetched(USER_WALLET_ID, customerSummary(kycStatus = CustomerSummary.KycStatus.DECLINED))

                // Assert
                verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }

        @Test
        fun `GIVEN pending from summary after rejection WHEN customer info returns rejected THEN sent again`() =
            runTest {
                // Arrange
                sender.onCustomerInfoFetched(USER_WALLET_ID, KycStatus.REJECTED)
                sender.onSummaryFetched(
                    userWalletId = USER_WALLET_ID,
                    summary = customerSummary(kycStatus = CustomerSummary.KycStatus.IN_PROGRESS),
                )

                // Act
                sender.onCustomerInfoFetched(USER_WALLET_ID, KycStatus.REJECTED)

                // Assert
                verify(exactly = 2) { analytics.send(TangemPayAnalyticsEvents.KycRejected()) }
            }
    }

    data class MappingModel(val summaryStatus: CustomerSummary.KycStatus, val expected: KycStatus?)

    private fun customerSummary(kycStatus: CustomerSummary.KycStatus) = CustomerSummary(
        customerId = "customer",
        customerStatus = CustomerSummary.CustomerStatus.NEW,
        isHidden = false,
        kycStatus = kycStatus,
        paymentAccount = CustomerSummary.PaymentAccount(
            id = null,
            activation = CustomerSummary.PaymentAccount.Activation(
                status = CustomerSummary.PaymentAccount.Activation.Status.NOT_STARTED,
                step = null,
                failureReason = null,
            ),
            cards = CustomerSummary.Cards(active = 0, frozen = 0, pending = 0),
        ),
        moneyAccountUsd = CustomerSummary.MoneyAccountUsd(
            id = null,
            activation = CustomerSummary.MoneyAccountUsd.Activation(
                status = CustomerSummary.MoneyAccountUsd.Activation.Status.NOT_STARTED,
                step = null,
                failureReason = null,
            ),
        ),
        moneyAccountEur = null,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}