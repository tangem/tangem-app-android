package com.tangem.features.polymarket.impl.common.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.account.PredictionPositionsValue
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.interactor.PredictionSubmitOrderError
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.domain.polymarket.model.PolymarketNewAccountAllowance
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PredictionOrderDraftError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderFees
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionOrderValidationError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.impl.main.model.PredictionWithdrawAvailability
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class PredictionsAnalyticsMappingTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CategoryMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN localized category with icon WHEN toAnalyticsCategory THEN returns English icon name`(
            model: IconModel,
        ) {
            // Arrange
            val category = PolymarketCategory(id = 1, label = "Локализовано", icon = model.icon)

            // Act
            val actual = category.toAnalyticsCategory()

            // Assert
            assertThat(actual.value).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN all category icons WHEN tested THEN every PolymarketCategoryIcon entry is covered`() {
            // Arrange
            val covered = provideTestModels().map(IconModel::icon)

            // Assert
            assertThat(covered).containsExactlyElementsIn(PolymarketCategoryIcon.entries)
        }

        @Test
        fun `GIVEN null category WHEN toAnalyticsCategory THEN returns None`() {
            // Arrange
            val category: PolymarketCategory? = null

            // Act
            val actual = category.toAnalyticsCategory()

            // Assert
            assertThat(actual.value).isEqualTo("None")
        }

        @Test
        fun `GIVEN category with null icon WHEN toAnalyticsCategory THEN returns Unknown`() {
            // Arrange
            val category = PolymarketCategory(id = 3, label = "Ciencia", icon = null)

            // Act
            val actual = category.toAnalyticsCategory()

            // Assert
            assertThat(actual.value).isEqualTo("Unknown")
        }

        private fun provideTestModels() = listOf(
            IconModel(icon = PolymarketCategoryIcon.WORLD, expected = "World"),
            IconModel(icon = PolymarketCategoryIcon.GEOPOLITICS, expected = "Geopolitics"),
            IconModel(icon = PolymarketCategoryIcon.ELECTIONS, expected = "Elections"),
            IconModel(icon = PolymarketCategoryIcon.SOCCER, expected = "Soccer"),
            IconModel(icon = PolymarketCategoryIcon.NBA, expected = "NBA"),
            IconModel(icon = PolymarketCategoryIcon.NFL, expected = "NFL"),
            IconModel(icon = PolymarketCategoryIcon.HOCKEY, expected = "Hockey"),
            IconModel(icon = PolymarketCategoryIcon.TENNIS, expected = "Tennis"),
            IconModel(icon = PolymarketCategoryIcon.FORMULA_1, expected = "Formula 1"),
            IconModel(icon = PolymarketCategoryIcon.TECH, expected = "Tech"),
            IconModel(icon = PolymarketCategoryIcon.ECONOMY, expected = "Economy"),
            IconModel(icon = PolymarketCategoryIcon.MENTIONS, expected = "Mentions"),
            IconModel(icon = PolymarketCategoryIcon.TRENDING, expected = "Trending"),
            IconModel(icon = PolymarketCategoryIcon.NEW, expected = "New"),
            IconModel(icon = PolymarketCategoryIcon.POLITICS, expected = "Politics"),
            IconModel(icon = PolymarketCategoryIcon.SPORTS, expected = "Sports"),
            IconModel(icon = PolymarketCategoryIcon.ESPORTS, expected = "Esports"),
            IconModel(icon = PolymarketCategoryIcon.CULTURE, expected = "Culture"),
            IconModel(icon = PolymarketCategoryIcon.WEATHER, expected = "Weather"),
            IconModel(icon = PolymarketCategoryIcon.FINANCE, expected = "Finance"),
            IconModel(icon = PolymarketCategoryIcon.CRYPTO, expected = "Crypto"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NewAccountAllowanceMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN allowance WHEN toAccountSetupAnalyticsEvent THEN returns expected event or null`(
            model: AllowanceModel,
        ) {
            // Act
            val actual = model.allowance.toAccountSetupAnalyticsEvent()

            // Assert
            val expectedId = if (model.expectedParams != null) "[Predictions] Account Setup Result" else null
            assertThat(actual?.id).isEqualTo(expectedId)
            assertThat(actual?.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            AllowanceModel(allowance = PolymarketNewAccountAllowance.ALLOWED, expectedParams = null),
            AllowanceModel(
                allowance = PolymarketNewAccountAllowance.REGION_BLOCKED,
                expectedParams = mapOf("Result" to "Region Blocked"),
            ),
            AllowanceModel(
                allowance = PolymarketNewAccountAllowance.UNDETERMINED,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Region Unknown"),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnboardingProgressMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN onboarding progress WHEN toAccountSetupAnalyticsEvent THEN returns expected event or null`(
            model: OnboardingProgressModel,
        ) {
            // Act
            val actual = model.progress.toAccountSetupAnalyticsEvent()

            // Assert
            val expectedId = if (model.expectedParams != null) "[Predictions] Account Setup Result" else null
            assertThat(actual?.id).isEqualTo(expectedId)
            assertThat(actual?.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            OnboardingProgressModel(
                progress = PolymarketOnboardingProgress.AwaitingSignature,
                expectedParams = null,
            ),
            OnboardingProgressModel(
                progress = PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
                expectedParams = null,
            ),
            OnboardingProgressModel(
                progress = PolymarketOnboardingProgress.Ready(isNewAccount = true),
                expectedParams = mapOf("Result" to "Success", "Account" to "New"),
            ),
            OnboardingProgressModel(
                progress = PolymarketOnboardingProgress.Ready(isNewAccount = false),
                expectedParams = mapOf("Result" to "Success", "Account" to "Restored"),
            ),
            failed(
                error = PolymarketOnboardingError.Signing(PolymarketSigningError.UserCancelled),
                expectedParams = mapOf("Result" to "Canceled"),
            ),
            failed(
                error = PolymarketOnboardingError.Signing(
                    PolymarketSigningError.SessionKey(
                        PolymarketSessionKeyError.SigningFailed(PolymarketSigningError.UserCancelled),
                    ),
                ),
                expectedParams = mapOf("Result" to "Canceled"),
            ),
            failed(
                error = PolymarketOnboardingError.Signing(PolymarketSigningError.NotDerived),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Derivation"),
            ),
            failed(
                error = PolymarketOnboardingError.Signing(PolymarketSigningError.MissingWallet),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Derivation"),
            ),
            failed(
                error = PolymarketOnboardingError.Signing(PolymarketSigningError.DerivationUnsupported),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Derivation"),
            ),
            failed(
                error = PolymarketOnboardingError.Signing(PolymarketSigningError.CardError),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Signing"),
            ),
            failed(
                error = PolymarketOnboardingError.Signing(PolymarketSigningError.Unknown),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Signing"),
            ),
            failed(
                error = PolymarketOnboardingError.Signing(
                    PolymarketSigningError.SessionKey(PolymarketSessionKeyError.KeyMissing),
                ),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Signing"),
            ),
            failed(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.RelayerRejected.Other(detail = null)),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Server Error"),
            ),
            failed(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.InvalidRequest),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Server Error"),
            ),
            failed(
                error = PolymarketOnboardingError.Wallet(PolymarketWalletError.Network),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Server Error"),
            ),
            failed(
                error = PolymarketOnboardingError.Network,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Server Error"),
            ),
            failed(
                error = PolymarketOnboardingError.Auth(PolymarketAuthError.Network),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Server Error"),
            ),
            failed(
                error = PolymarketOnboardingError.Auth(PolymarketAuthError.InvalidSignature),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Credentials"),
            ),
            failed(
                error = PolymarketOnboardingError.Auth(PolymarketAuthError.RateLimited),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Credentials"),
            ),
            failed(
                error = PolymarketOnboardingError.AddressMismatch(expected = "0x1", actual = "0x2"),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Address Mismatch"),
            ),
            failed(
                error = PolymarketOnboardingError.DeploymentFailed,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Deployment Failed"),
            ),
            failed(
                error = PolymarketOnboardingError.ApprovalsFailed,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Approvals Failed"),
            ),
            failed(
                error = PolymarketOnboardingError.WalletBusy(PolymarketDepositWalletLock.Busy.APPROVALS),
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Unknown"),
            ),
            failed(
                error = PolymarketOnboardingError.Unknown,
                expectedParams = mapOf("Result" to "Failed", "Error Code" to "Unknown"),
            ),
        )

        private fun failed(
            error: PolymarketOnboardingError,
            expectedParams: Map<String, String>,
        ) = OnboardingProgressModel(
            progress = PolymarketOnboardingProgress.Failed(error = error, isRetryable = true),
            expectedParams = expectedParams,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EntrySourceMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN PolymarketEntrySource WHEN toAnalyticsEntrySource THEN maps to expected value`(
            model: EntrySourceModel,
        ) {
            // Act
            val actual = model.source.toAnalyticsEntrySource()

            // Assert
            assertThat(actual.value).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN all entry sources WHEN tested THEN every PolymarketEntrySource entry is covered`() {
            // Arrange
            val covered = provideTestModels().map(EntrySourceModel::source)

            // Assert
            assertThat(covered).containsExactlyElementsIn(PolymarketEntrySource.entries)
        }

        private fun provideTestModels() = listOf(
            EntrySourceModel(source = PolymarketEntrySource.TANGEM_FEED, expected = "Tangem Feed"),
            EntrySourceModel(source = PolymarketEntrySource.ALL_SERVICES, expected = "All Services"),
            EntrySourceModel(source = PolymarketEntrySource.ACCOUNT_ROW, expected = "Account Row"),
            EntrySourceModel(source = PolymarketEntrySource.DEEPLINK, expected = "Deeplink"),
            EntrySourceModel(source = PolymarketEntrySource.OTHER, expected = "Other"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderSideMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN order side WHEN toAnalyticsAction THEN returns expected value`(model: SideModel) {
            // Act
            val actual = model.side.toAnalyticsAction()

            // Assert
            assertThat(actual.value).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SideModel(side = PredictionOrderSide.BUY, expected = "Open"),
            SideModel(side = PredictionOrderSide.SELL, expected = "Close"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PlaceResultMapping {

        private val sampleOrder = PredictionsAnalytics.Order(
            action = PredictionsAnalytics.OrderAction.Open,
            origin = PredictionsAnalytics.Origin.discovery(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS),
            ),
            event = PredictionsAnalytics.EventProperties(id = "ev-1", slug = "slug-1", type = "soccer"),
        )

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN PlaceResultUM WHEN toOrderResultAnalyticsEvent THEN maps to expected result and amounts`(
            model: PlaceResultModel,
        ) {
            // Act
            val actual = model.result.toOrderResultAnalyticsEvent(order = sampleOrder, quote = sampleQuote())

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Order Result")
            assertThat(actual.params).isEqualTo(
                mapOf(
                    "Action" to "Open",
                    "Source" to "Discovery",
                    "Category" to "Sports",
                    "Event ID" to "ev-1",
                    "Event Slug" to "slug-1",
                    "Event Type" to "soccer",
                    "Result" to model.expectedResult,
                ),
            )
            assertThat(actual.numericParams).isEqualTo(mapOf("Amount USD" to 10.25, "To Win USD" to 23.4))
        }

        @Test
        fun `GIVEN Close order WHEN PlaceResultUM mapped THEN To Win USD is omitted`() {
            // Arrange
            val closeOrder = sampleOrder.copy(action = PredictionsAnalytics.OrderAction.Close)
            val result = PlaceResultUM.Filled(placedAt = 1L, collateralAmount = BigDecimal.TEN, shares = BigDecimal.ONE)

            // Act
            val actual = result.toOrderResultAnalyticsEvent(
                order = closeOrder,
                quote = sampleQuote(side = PredictionOrderSide.SELL),
            )

            // Assert
            assertThat(actual.numericParams).isEqualTo(mapOf("Amount USD" to 10.25))
        }

        private fun provideTestModels() = listOf(
            PlaceResultModel(
                result = PlaceResultUM.Filled(placedAt = 1L, collateralAmount = BigDecimal.TEN, shares = BigDecimal.ONE),
                expectedResult = "Filled",
            ),
            PlaceResultModel(
                result = PlaceResultUM.PartiallyFilled(
                    placedAt = 1L,
                    filledCollateral = BigDecimal.ONE,
                    requestedCollateral = BigDecimal.TEN,
                    shares = BigDecimal.ONE,
                ),
                expectedResult = "Partially Filled",
            ),
            PlaceResultModel(
                result = PlaceResultUM.NotFilled(placedAt = 1L),
                expectedResult = "Not Filled",
            ),
            PlaceResultModel(
                result = PlaceResultUM.StillProcessing(placedAt = 1L),
                expectedResult = "Processing",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderFailureMapping {

        private val sampleOrder = PredictionsAnalytics.Order(
            action = PredictionsAnalytics.OrderAction.Close,
            origin = PredictionsAnalytics.Origin.PositionDetails,
            event = PredictionsAnalytics.EventProperties(id = "ev-2", slug = null, type = "politics"),
        )

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN PredictionOrderFailure WHEN toOrderResultAnalyticsEvent THEN maps to expected outcome without amounts`(
            model: OrderFailureModel,
        ) {
            // Act
            val actual = model.failure.toOrderResultAnalyticsEvent(order = sampleOrder)

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Order Result")
            assertThat(actual.params).isEqualTo(model.expectedParams)
            assertThat(actual.numericParams).isEmpty()
        }

        private fun provideTestModels(): List<OrderFailureModel> {
            val base = mapOf(
                "Action" to "Close",
                "Source" to "Position Details",
                "Category" to "None",
                "Event ID" to "ev-2",
                "Event Type" to "politics",
            )
            return listOf(
                OrderFailureModel(
                    failure = PredictionOrderFailure.Signing(PolymarketSigningError.UserCancelled),
                    expectedParams = base + ("Result" to "Canceled"),
                ),
                OrderFailureModel(
                    failure = PredictionOrderFailure.Signing(
                        PolymarketSigningError.SessionKey(
                            PolymarketSessionKeyError.SigningFailed(PolymarketSigningError.UserCancelled),
                        ),
                    ),
                    expectedParams = base + ("Result" to "Canceled"),
                ),
                OrderFailureModel(
                    failure = PredictionOrderFailure.Signing(PolymarketSigningError.CardError),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Not Sent"),
                ),
                OrderFailureModel(
                    failure = PredictionOrderFailure.Signing(
                        PolymarketSigningError.SessionKey(PolymarketSessionKeyError.KeyMissing),
                    ),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Not Sent"),
                ),
                OrderFailureModel(
                    failure = PredictionOrderFailure.Draft(PredictionOrderDraftError.UnknownMarketVersion),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Not Sent"),
                ),
                OrderFailureModel(
                    failure = PredictionOrderFailure.Invalid(
                        PredictionOrderValidationError.PriceOutOfRange(BigDecimal.TEN),
                    ),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Not Sent"),
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SubmitOrderErrorMapping {

        private val sampleOrder = PredictionsAnalytics.Order(
            action = PredictionsAnalytics.OrderAction.Open,
            origin = PredictionsAnalytics.Origin.eventDetails(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
            ),
            event = PredictionsAnalytics.EventProperties(id = "ev-3", slug = "btc-5m", type = "crypto_up_down"),
        )

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN PredictionSubmitOrderError WHEN toOrderResultAnalyticsEvent THEN maps to expected event or null`(
            model: SubmitOrderErrorModel,
        ) {
            // Act
            val actual = model.error.toOrderResultAnalyticsEvent(order = sampleOrder, quote = sampleQuote())

            // Assert
            val expectedId = if (model.expectedParams != null) "[Predictions] Order Result" else null
            assertThat(actual?.id).isEqualTo(expectedId)
            assertThat(actual?.params).isEqualTo(model.expectedParams)
            if (model.expectedParams != null) {
                assertThat(actual?.numericParams).isEqualTo(model.expectedNumericParams)
            }
        }

        private fun provideTestModels(): List<SubmitOrderErrorModel> {
            val base = mapOf(
                "Action" to "Open",
                "Source" to "Event Details",
                "Category" to "Crypto",
                "Event ID" to "ev-3",
                "Event Slug" to "btc-5m",
                "Event Type" to "crypto_up_down",
            )
            return listOf(
                SubmitOrderErrorModel(
                    error = PredictionSubmitOrderError.SessionKeyUnavailable,
                    expectedParams = null,
                ),
                SubmitOrderErrorModel(
                    error = PredictionSubmitOrderError.Unanswered(
                        orderHash = "0xabc",
                        route = PredictionOrderSigningRoute.Owner,
                        detail = "timeout",
                    ),
                    expectedParams = null,
                ),
                SubmitOrderErrorModel(
                    error = PredictionSubmitOrderError.MarketClosed,
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Unknown"),
                ),
                SubmitOrderErrorModel(
                    error = PredictionSubmitOrderError.NotSigned(
                        PredictionOrderFailure.Signing(PolymarketSigningError.UserCancelled),
                    ),
                    expectedParams = base + ("Result" to "Canceled"),
                ),
                SubmitOrderErrorModel(
                    error = PredictionSubmitOrderError.NotPlaced(
                        PredictionPlaceOrderError.Rejected(detail = "insufficient"),
                    ),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Rejected"),
                    expectedNumericParams = mapOf("Amount USD" to 10.25, "To Win USD" to 23.4),
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PlaceOrderErrorMapping {

        private val sampleOrder = PredictionsAnalytics.Order(
            action = PredictionsAnalytics.OrderAction.Open,
            origin = PredictionsAnalytics.Origin.Search,
            event = PredictionsAnalytics.EventProperties(id = "ev-4", slug = null, type = null),
        )

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN PredictionPlaceOrderError WHEN toOrderResultAnalyticsEvent THEN maps to expected outcome`(
            model: PlaceOrderErrorModel,
        ) {
            // Act
            val actual = model.error.toOrderResultAnalyticsEvent(order = sampleOrder, quote = sampleQuote())

            // Assert
            assertThat(actual.id).isEqualTo("[Predictions] Order Result")
            assertThat(actual.params).isEqualTo(model.expectedParams)
            assertThat(actual.numericParams).isEqualTo(model.expectedNumericParams)
        }

        private fun provideTestModels(): List<PlaceOrderErrorModel> {
            val base = mapOf(
                "Action" to "Open",
                "Source" to "Search",
                "Category" to "None",
                "Event ID" to "ev-4",
                "Event Type" to "Unknown",
            )
            val amounts = mapOf("Amount USD" to 10.25, "To Win USD" to 23.4)
            return listOf(
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.NoLiquidity(detail = null),
                    expectedParams = base + ("Result" to "Not Filled"),
                    expectedNumericParams = amounts,
                ),
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.Rejected(detail = "insufficient balance"),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Rejected"),
                    expectedNumericParams = amounts,
                ),
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.NotSent(detail = "timeout"),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Not Sent"),
                ),
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.NoConnection,
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Not Sent"),
                ),
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.Unauthorized(detail = null),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Unknown"),
                ),
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.SessionKeyRefused(httpCode = 400, reason = "bad sig"),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Unknown"),
                ),
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.Ambiguous(detail = null, orderHash = "0xabc"),
                    expectedParams = base + ("Result" to "Processing"),
                    expectedNumericParams = amounts,
                ),
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.MarketClosed,
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Unknown"),
                ),
                PlaceOrderErrorModel(
                    error = PredictionPlaceOrderError.InsufficientBalance(detail = "not enough balance / allowance"),
                    expectedParams = base + mapOf("Result" to "Failed", "Error Code" to "Rejected"),
                    expectedNumericParams = amounts,
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WithdrawMapping {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN account status and requisites WHEN toWithdrawAnalyticsEvent THEN maps to expected event or null`(
            model: WithdrawMappingModel,
        ) {
            // Act
            val actual = toWithdrawAnalyticsEvent(status = model.status, withdraw = model.withdraw)

            // Assert
            val expectedId = if (model.expectedParams != null) "[Predictions] Button - Withdraw" else null
            assertThat(actual?.id).isEqualTo(expectedId)
            assertThat(actual?.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels(): List<WithdrawMappingModel> {
            val activeWithFunds = PredictionAccountStatusValue.Active(
                source = StatusSource.ACTUAL,
                balance = BigDecimal.TEN,
                fiatRate = BigDecimal.ONE,
                depositCurrency = mockk(relaxed = true),
                depositAddress = "0x1",
                positions = PredictionPositionsValue.Unknown,
            )
            return listOf(
                WithdrawMappingModel(
                    status = activeWithFunds,
                    withdraw = PredictionWithdrawAvailability.State.LOADING,
                    expectedParams = null,
                ),
                WithdrawMappingModel(
                    status = activeWithFunds,
                    withdraw = PredictionWithdrawAvailability.State.UNAVAILABLE,
                    expectedParams = mapOf("State" to "Unavailable", "Reason" to "Account Unavailable"),
                ),
                WithdrawMappingModel(
                    status = null,
                    withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
                    expectedParams = mapOf("State" to "Unavailable", "Reason" to "Balance Unavailable"),
                ),
                WithdrawMappingModel(
                    status = activeWithFunds.copy(balance = BigDecimal.ZERO),
                    withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
                    expectedParams = mapOf("State" to "Unavailable", "Reason" to "Empty Balance"),
                ),
                WithdrawMappingModel(
                    status = activeWithFunds,
                    withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
                    expectedParams = mapOf("State" to "Available"),
                ),
            )
        }
    }

    private fun sampleQuote(side: PredictionOrderSide = PredictionOrderSide.BUY) = PredictionOrderQuote(
        status = PredictionQuoteStatus.FULL,
        side = side,
        shares = BigDecimal("23.4"),
        notional = BigDecimal("10.00"),
        expectedExecutionAmount = BigDecimal("23.404"),
        averagePrice = BigDecimal("0.42"),
        worstCasePrice = BigDecimal("0.43"),
        fees = PredictionOrderFees(
            market = BigDecimal("0.10"),
            builder = BigDecimal("0.15"),
            total = BigDecimal("0.25"),
        ),
        total = BigDecimal("10.254"),
        builderCode = "tangem",
        minOrderSize = BigDecimal.ONE,
        minOrderAmount = null,
        tickSize = BigDecimal("0.01"),
        isLive = false,
        version = PolymarketMarketVersion.V1,
        exchange = null,
        signingDomainVersion = null,
    )

    internal data class EntrySourceModel(val source: PolymarketEntrySource, val expected: String)

    internal data class IconModel(val icon: PolymarketCategoryIcon, val expected: String)

    internal data class AllowanceModel(
        val allowance: PolymarketNewAccountAllowance,
        val expectedParams: Map<String, String>?,
    )

    internal data class OnboardingProgressModel(
        val progress: PolymarketOnboardingProgress,
        val expectedParams: Map<String, String>?,
    )

    internal data class SideModel(val side: PredictionOrderSide, val expected: String)

    internal data class PlaceResultModel(val result: PlaceResultUM, val expectedResult: String)

    internal data class OrderFailureModel(
        val failure: PredictionOrderFailure,
        val expectedParams: Map<String, String>,
    )

    internal data class PlaceOrderErrorModel(
        val error: PredictionPlaceOrderError,
        val expectedParams: Map<String, String>,
        val expectedNumericParams: Map<String, Double> = emptyMap(),
    )

    internal data class SubmitOrderErrorModel(
        val error: PredictionSubmitOrderError,
        val expectedParams: Map<String, String>?,
        val expectedNumericParams: Map<String, Double> = emptyMap(),
    )

    internal data class WithdrawMappingModel(
        val status: PredictionAccountStatusValue.Active?,
        val withdraw: PredictionWithdrawAvailability.State,
        val expectedParams: Map<String, String>?,
    )
}