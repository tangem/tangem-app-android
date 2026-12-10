package com.tangem.features.polymarket.impl.common.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class PredictionsAnalyticsEventTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WelcomeScreenOpened {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN entry source WHEN WelcomeScreenOpened created THEN id and params match spec`(
            model: ScreenOpenedModel,
        ) {
            // Act
            val actual = PredictionsAnalyticsEvent.WelcomeScreenOpened(source = model.source)

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Welcome Screen Opened")
            assertThat(actual.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = entrySourceTestModels()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnboardingScreenOpened {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN screen source WHEN OnboardingScreenOpened created THEN id and params match spec`(
            model: OnboardingScreenOpenedModel,
        ) {
            // Act
            val actual = PredictionsAnalyticsEvent.OnboardingScreenOpened(source = model.source)

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Onboarding Screen Opened")
            assertThat(actual.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            OnboardingScreenOpenedModel(source = null, expectedParams = emptyMap()),
            OnboardingScreenOpenedModel(
                source = AnalyticsParam.ScreensSources.AllServices,
                expectedParams = mapOf("Source" to "All Services"),
            ),
        )
    }

    internal data class OnboardingScreenOpenedModel(
        val source: AnalyticsParam.ScreensSources?,
        val expectedParams: Map<String, String>,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MainScreenOpened {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN entry source WHEN MainScreenOpened created THEN id and params match spec`(
            model: ScreenOpenedModel,
        ) {
            // Act
            val actual = PredictionsAnalyticsEvent.MainScreenOpened(source = model.source)

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Main Screen Opened")
            assertThat(actual.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = entrySourceTestModels()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccountSetupResult {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN setup outcome WHEN AccountSetupResult created THEN id and params match spec`(
            model: AccountSetupModel,
        ) {
            // Act
            val actual = PredictionsAnalyticsEvent.AccountSetupResult(
                result = model.result,
                account = model.account,
                errorCode = model.errorCode,
            )

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Account Setup Result")
            assertThat(actual.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Success,
                account = PredictionsAnalytics.Account.New,
                expectedParams = mapOf("Result" to "Success", "Account" to "New"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Success,
                account = PredictionsAnalytics.Account.Restored,
                expectedParams = mapOf("Result" to "Success", "Account" to "Restored"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Pending,
                expectedParams = mapOf("Result" to "Pending"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Canceled,
                expectedParams = mapOf("Result" to "Canceled"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.RegionBlocked,
                expectedParams = mapOf("Result" to "Region Blocked"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.Derivation,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Derivation"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.Signing,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Signing"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.ServerError,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Server Error"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.AddressMismatch,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Address Mismatch"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.RegionUnknown,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Region Unknown"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.WalletIdTaken,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Wallet Id Taken"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.Credentials,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Credentials"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.DeploymentFailed,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Deployment Failed"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.ApprovalsFailed,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Approvals Failed"),
            ),
            AccountSetupModel(
                result = PredictionsAnalytics.AccountSetupResult.Failed,
                errorCode = PredictionsAnalytics.AccountSetupErrorCode.Unknown,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Unknown"),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EventScreenOpened {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN origin and event properties WHEN EventScreenOpened created THEN id and params match spec`(
            model: EventOpenedModel,
        ) {
            // Act
            val actual = PredictionsAnalyticsEvent.EventScreenOpened(
                origin = model.origin,
                event = model.event,
            )

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Event Screen Opened")
            assertThat(actual.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            EventOpenedModel(
                origin = PredictionsAnalytics.Origin.discovery(
                    PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
                ),
                event = PredictionsAnalytics.EventProperties(
                    id = "123",
                    slug = "btc-up-or-down",
                    type = "crypto_up_down",
                ),
                expectedParams = mapOf(
                    "Source" to "Discovery",
                    "Category" to "Crypto",
                    "Event ID" to "123",
                    "Event Slug" to "btc-up-or-down",
                    "Event Type" to "crypto_up_down",
                ),
            ),
            EventOpenedModel(
                origin = PredictionsAnalytics.Origin.categoryScreen(
                    PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS),
                ),
                event = PredictionsAnalytics.EventProperties(
                    id = "456",
                    slug = "arsenal-vs-chelsea",
                    type = "soccer",
                ),
                expectedParams = mapOf(
                    "Source" to "Category Screen (See all)",
                    "Category" to "Sports",
                    "Event ID" to "456",
                    "Event Slug" to "arsenal-vs-chelsea",
                    "Event Type" to "soccer",
                ),
            ),
            EventOpenedModel(
                origin = PredictionsAnalytics.Origin.Search,
                event = PredictionsAnalytics.EventProperties(id = "789", slug = "  ", type = null),
                expectedParams = mapOf(
                    "Source" to "Search",
                    "Category" to "None",
                    "Event ID" to "789",
                    "Event Type" to "Unknown",
                ),
            ),
            EventOpenedModel(
                origin = PredictionsAnalytics.Origin.PositionDetails,
                event = PredictionsAnalytics.EventProperties(id = "321", slug = null, type = "politics"),
                expectedParams = mapOf(
                    "Source" to "Position Details",
                    "Category" to "None",
                    "Event ID" to "321",
                    "Event Type" to "politics",
                ),
            ),
            EventOpenedModel(
                origin = PredictionsAnalytics.Origin.Activity,
                event = PredictionsAnalytics.EventProperties(id = "654", slug = "fed-rate", type = ""),
                expectedParams = mapOf(
                    "Source" to "Activity",
                    "Category" to "None",
                    "Event ID" to "654",
                    "Event Slug" to "fed-rate",
                    "Event Type" to "Unknown",
                ),
            ),
            EventOpenedModel(
                origin = PredictionsAnalytics.Origin.Other,
                event = PredictionsAnalytics.EventProperties(id = "999", slug = null, type = null),
                expectedParams = mapOf(
                    "Source" to "Other",
                    "Category" to "None",
                    "Event ID" to "999",
                    "Event Type" to "Unknown",
                ),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderScreenOpened {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN order context WHEN OrderScreenOpened created THEN id and params match spec`(
            model: OrderOpenedModel,
        ) {
            // Act
            val actual = PredictionsAnalyticsEvent.OrderScreenOpened(order = model.order)

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Order Screen Opened")
            assertThat(actual.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            OrderOpenedModel(
                order = PredictionsAnalytics.Order(
                    action = PredictionsAnalytics.OrderAction.Open,
                    origin = PredictionsAnalytics.Origin.discovery(
                        PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS),
                    ),
                    event = PredictionsAnalytics.EventProperties(
                        id = "101",
                        slug = "match-slug",
                        type = "soccer",
                    ),
                ),
                expectedParams = mapOf(
                    "Action" to "Open",
                    "Source" to "Discovery",
                    "Category" to "Sports",
                    "Event ID" to "101",
                    "Event Slug" to "match-slug",
                    "Event Type" to "soccer",
                ),
            ),
            OrderOpenedModel(
                order = PredictionsAnalytics.Order(
                    action = PredictionsAnalytics.OrderAction.Open,
                    origin = PredictionsAnalytics.Origin.categoryScreen(
                        PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
                    ),
                    event = PredictionsAnalytics.EventProperties(
                        id = "102",
                        slug = "btc-5m",
                        type = "crypto_up_down",
                    ),
                ),
                expectedParams = mapOf(
                    "Action" to "Open",
                    "Source" to "Category Screen (See all)",
                    "Category" to "Crypto",
                    "Event ID" to "102",
                    "Event Slug" to "btc-5m",
                    "Event Type" to "crypto_up_down",
                ),
            ),
            OrderOpenedModel(
                order = PredictionsAnalytics.Order(
                    action = PredictionsAnalytics.OrderAction.Open,
                    origin = PredictionsAnalytics.Origin.Search,
                    event = PredictionsAnalytics.EventProperties(id = "103", slug = null, type = null),
                ),
                expectedParams = mapOf(
                    "Action" to "Open",
                    "Source" to "Search",
                    "Category" to "None",
                    "Event ID" to "103",
                    "Event Type" to "Unknown",
                ),
            ),
            OrderOpenedModel(
                order = PredictionsAnalytics.Order(
                    action = PredictionsAnalytics.OrderAction.Open,
                    origin = PredictionsAnalytics.Origin.eventDetails(
                        PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
                    ),
                    event = PredictionsAnalytics.EventProperties(id = "104", slug = "eth-15m", type = "crypto_up_down"),
                ),
                expectedParams = mapOf(
                    "Action" to "Open",
                    "Source" to "Event Details",
                    "Category" to "Crypto",
                    "Event ID" to "104",
                    "Event Slug" to "eth-15m",
                    "Event Type" to "crypto_up_down",
                ),
            ),
            OrderOpenedModel(
                order = PredictionsAnalytics.Order(
                    action = PredictionsAnalytics.OrderAction.Close,
                    origin = PredictionsAnalytics.Origin.PositionDetails,
                    event = PredictionsAnalytics.EventProperties(id = "105", slug = null, type = "politics"),
                ),
                expectedParams = mapOf(
                    "Action" to "Close",
                    "Source" to "Position Details",
                    "Category" to "None",
                    "Event ID" to "105",
                    "Event Type" to "politics",
                ),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderResult {

        private val sampleOrder = PredictionsAnalytics.Order(
            action = PredictionsAnalytics.OrderAction.Open,
            origin = PredictionsAnalytics.Origin.eventDetails(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
            ),
            event = PredictionsAnalytics.EventProperties(
                id = "ev-1",
                slug = "btc-5m",
                type = "crypto_up_down",
            ),
        )

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN order outcome WHEN OrderResult created THEN id, params and numericParams match spec`(
            model: OrderResultModel,
        ) {
            // Act
            val actual = PredictionsAnalyticsEvent.OrderResult(
                order = sampleOrder,
                result = model.result,
                errorCode = model.errorCode,
                amounts = model.amounts,
            )

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Order Result")
            assertThat(actual.params).isEqualTo(model.expectedParams)
            assertThat(actual.numericParams).isEqualTo(model.expectedNumericParams)
        }

        private fun provideTestModels(): List<OrderResultModel> {
            val base = mapOf(
                "Action" to "Open",
                "Source" to "Event Details",
                "Category" to "Crypto",
                "Event ID" to "ev-1",
                "Event Slug" to "btc-5m",
                "Event Type" to "crypto_up_down",
            )
            val openAmounts = PredictionsAnalytics.OrderAmounts(
                amountUsd = BigDecimal("100.5051"),
                toWinUsd = BigDecimal("210.004"),
            )
            val closeAmounts = PredictionsAnalytics.OrderAmounts(
                amountUsd = BigDecimal("42.999"),
                toWinUsd = null,
            )
            return listOf(
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.Filled,
                    amounts = openAmounts,
                    expectedParams = base + ("Result" to "Filled"),
                    expectedNumericParams = mapOf("Amount USD" to 100.51, "To Win USD" to 210.0),
                ),
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.PartiallyFilled,
                    amounts = closeAmounts,
                    expectedParams = base + ("Result" to "Partially Filled"),
                    expectedNumericParams = mapOf("Amount USD" to 43.0),
                ),
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.NotFilled,
                    amounts = openAmounts,
                    expectedParams = base + ("Result" to "Not Filled"),
                    expectedNumericParams = mapOf("Amount USD" to 100.51, "To Win USD" to 210.0),
                ),
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.Processing,
                    amounts = openAmounts,
                    expectedParams = base + ("Result" to "Processing"),
                    expectedNumericParams = mapOf("Amount USD" to 100.51, "To Win USD" to 210.0),
                ),
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.Canceled,
                    expectedParams = base + ("Result" to "Canceled"),
                ),
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.Rejected,
                    amounts = openAmounts,
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Rejected"),
                    expectedNumericParams = mapOf("Amount USD" to 100.51, "To Win USD" to 210.0),
                ),
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.NotSent,
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Not Sent"),
                ),
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.QuoteExpired,
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Quote Expired"),
                ),
                OrderResultModel(
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.Unknown,
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Unknown"),
                ),
            )
        }
    }

    @Nested
    inner class ButtonAddFunds {

        @Test
        fun `GIVEN ButtonAddFunds WHEN created THEN id and empty params match spec`() {
            // Act
            val actual = PredictionsAnalyticsEvent.ButtonAddFunds()

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Button - Add Funds")
            assertThat(actual.params).isEqualTo(emptyMap<String, String>())
        }

        @Test
        fun `GIVEN two ButtonAddFunds instances WHEN first is enriched THEN second keeps empty params`() {
            // Arrange
            val first = PredictionsAnalyticsEvent.ButtonAddFunds()
            val second = PredictionsAnalyticsEvent.ButtonAddFunds()

            // Act
            first.withParams(mapOf("Context" to "Wallet"))

            // Assert
            assertThat(second.params).isEqualTo(emptyMap<String, String>())
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ButtonWithdraw {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN withdraw state WHEN ButtonWithdraw created THEN id and params match spec`(
            model: WithdrawModel,
        ) {
            // Act
            val actual = PredictionsAnalyticsEvent.ButtonWithdraw(
                state = model.state,
                reason = model.reason,
            )

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Button - Withdraw")
            assertThat(actual.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            WithdrawModel(
                state = PredictionsAnalytics.WithdrawState.Available,
                expectedParams = mapOf("State" to "Available"),
            ),
            WithdrawModel(
                state = PredictionsAnalytics.WithdrawState.Unavailable,
                reason = PredictionsAnalytics.WithdrawReason.EmptyBalance,
                expectedParams = mapOf("State" to "Unavailable", "Reason" to "Empty Balance"),
            ),
            WithdrawModel(
                state = PredictionsAnalytics.WithdrawState.Unavailable,
                reason = PredictionsAnalytics.WithdrawReason.BelowMinimum,
                expectedParams = mapOf("State" to "Unavailable", "Reason" to "Below Minimum"),
            ),
            WithdrawModel(
                state = PredictionsAnalytics.WithdrawState.Unavailable,
                reason = PredictionsAnalytics.WithdrawReason.WithdrawalInProgress,
                expectedParams = mapOf("State" to "Unavailable", "Reason" to "Withdrawal In Progress"),
            ),
            WithdrawModel(
                state = PredictionsAnalytics.WithdrawState.Unavailable,
                reason = PredictionsAnalytics.WithdrawReason.BalanceUnavailable,
                expectedParams = mapOf("State" to "Unavailable", "Reason" to "Balance Unavailable"),
            ),
            WithdrawModel(
                state = PredictionsAnalytics.WithdrawState.Unavailable,
                reason = PredictionsAnalytics.WithdrawReason.AccountUnavailable,
                expectedParams = mapOf("State" to "Unavailable", "Reason" to "Account Unavailable"),
            ),
            WithdrawModel(
                state = PredictionsAnalytics.WithdrawState.Unavailable,
                reason = PredictionsAnalytics.WithdrawReason.MinimumUnknown,
                expectedParams = mapOf("State" to "Unavailable", "Reason" to "Minimum Unknown"),
            ),
        )
    }

    private fun entrySourceTestModels() = listOf(
        ScreenOpenedModel(
            source = PredictionsAnalytics.EntrySource.TangemFeed,
            expectedParams = mapOf("Source" to "Tangem Feed"),
        ),
        ScreenOpenedModel(
            source = PredictionsAnalytics.EntrySource.AllServices,
            expectedParams = mapOf("Source" to "All Services"),
        ),
        ScreenOpenedModel(
            source = PredictionsAnalytics.EntrySource.AccountRow,
            expectedParams = mapOf("Source" to "Account Row"),
        ),
        ScreenOpenedModel(
            source = PredictionsAnalytics.EntrySource.Deeplink,
            expectedParams = mapOf("Source" to "Deeplink"),
        ),
        ScreenOpenedModel(
            source = PredictionsAnalytics.EntrySource.Onboarding,
            expectedParams = mapOf("Source" to "Onboarding"),
        ),
        ScreenOpenedModel(
            source = PredictionsAnalytics.EntrySource.Other,
            expectedParams = mapOf("Source" to "Other"),
        ),
    )

    internal data class ScreenOpenedModel(
        val source: PredictionsAnalytics.EntrySource,
        val expectedParams: Map<String, String>,
    )

    internal data class AccountSetupModel(
        val result: PredictionsAnalytics.AccountSetupResult,
        val account: PredictionsAnalytics.Account? = null,
        val errorCode: PredictionsAnalytics.AccountSetupErrorCode? = null,
        val expectedParams: Map<String, String>,
    )

    internal data class EventOpenedModel(
        val origin: PredictionsAnalytics.Origin,
        val event: PredictionsAnalytics.EventProperties,
        val expectedParams: Map<String, String>,
    )

    internal data class OrderOpenedModel(
        val order: PredictionsAnalytics.Order,
        val expectedParams: Map<String, String>,
    )

    internal data class OrderResultModel(
        val result: PredictionsAnalytics.OrderResult,
        val errorCode: PredictionsAnalytics.OrderErrorCode? = null,
        val amounts: PredictionsAnalytics.OrderAmounts? = null,
        val expectedParams: Map<String, String>,
        val expectedNumericParams: Map<String, Double> = emptyMap(),
    )

    internal data class WithdrawModel(
        val state: PredictionsAnalytics.WithdrawState,
        val reason: PredictionsAnalytics.WithdrawReason? = null,
        val expectedParams: Map<String, String>,
    )
}