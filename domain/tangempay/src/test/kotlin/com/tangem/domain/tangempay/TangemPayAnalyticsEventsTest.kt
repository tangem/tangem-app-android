package com.tangem.domain.tangempay

import com.tangem.domain.tangempay.model.TangemPayEntryPoint
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.account.TangemPayTariffPlan
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.KycSdkOpenFailReason
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.KycSdkStatus
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.KycSheetCloseMethod
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.NoticeState
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayAnalyticsEventsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN tangem pay event WHEN created THEN id and params match the spec`(model: EventModel) {
        // Act
        val event = model.event

        // Assert
        assertThat(event.id).isEqualTo(model.expectedId)
        assertThat(event.params).isEqualTo(model.expectedParams)
    }

    @ParameterizedTest
    @MethodSource("provideProductSetModels")
    fun `GIVEN offered products WHEN product set picked THEN its value matches the spec`(model: ProductSetModel) {
        // Act
        val productSet = TangemPayAnalyticsEvents.ProductSet.of(model.products)

        // Assert
        assertThat(productSet?.value).isEqualTo(model.expectedValue)
    }

    @ParameterizedTest
    @MethodSource("provideOrderErrorModels")
    fun `GIVEN order error WHEN order failed event created THEN error code matches the spec`(model: OrderErrorModel) {
        // Act
        val event = TangemPayAnalyticsEvents.OnboardingOrderFailed(error = model.error, availableProducts = emptySet())

        // Assert
        assertThat(event.id).isEqualTo("[Visa Onboarding] Onboarding Order Failed")
        assertThat(event.params).isEqualTo(mapOf("error_code" to model.expectedCode))
    }

    internal data class OrderErrorModel(val error: TangemPayApiError, val expectedCode: String)

    @ParameterizedTest
    @MethodSource("provideMinutesBandModels")
    fun `GIVEN time since order WHEN activation finished event created THEN minutes band matches the spec`(
        model: MinutesBandModel,
    ) {
        // Act
        val event = TangemPayAnalyticsEvents.ProductActivationFinished(
            product = TangemPayAnalyticsEvents.Product.CARD,
            result = TangemPayAnalyticsEvents.ActivationResult.ACTIVE,
            failureReason = null,
            sinceOrder = model.sinceOrder,
            plan = null,
        )

        // Assert
        assertThat(event.params["minutes_since_order"]).isEqualTo(model.expectedBand)
    }

    internal data class MinutesBandModel(val sinceOrder: Duration, val expectedBand: String)

    internal data class EventModel(
        val event: TangemPayAnalyticsEvents,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    )

    internal data class ProductSetModel(val products: Set<TangemPayProduct>, val expectedValue: String?)

    private fun provideTestModels() = listOf(
        EventModel(
            event = TangemPayAnalyticsEvents.MainScreenOpened(additionalVerificationNotice = NoticeState.SHOWN),
            expectedId = "[Visa Screen] Visa Main Screen Opened",
            expectedParams = mapOf("additional_verification_notice" to "shown"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.MainScreenOpened(additionalVerificationNotice = NoticeState.NOT_SHOWN),
            expectedId = "[Visa Screen] Visa Main Screen Opened",
            expectedParams = mapOf("additional_verification_notice" to "not_shown"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.TermsAndLimitsClicked(product = TangemPayAnalyticsEvents.Product.CARD),
            expectedId = "[Visa Screen] Button - Terms And Limits",
            expectedParams = mapOf("product" to "card"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.TermsAndLimitsClicked(product = TangemPayAnalyticsEvents.Product.ACCOUNT),
            expectedId = "[Visa Screen] Button - Terms And Limits",
            expectedParams = mapOf("product" to "account"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.TransactionInListClicked(
                product = TangemPayAnalyticsEvents.Product.CARD,
                type = "spend",
                status = "declined",
            ),
            expectedId = "[Visa Screen] Clicked On Transaction In List",
            expectedParams = mapOf("product" to "card", "type" to "spend", "status" to "declined"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.TransactionInListClicked(
                product = TangemPayAnalyticsEvents.Product.ACCOUNT,
                type = "deposit",
                status = "completed",
            ),
            expectedId = "[Visa Screen] Clicked On Transaction In List",
            expectedParams = mapOf("product" to "account", "type" to "deposit", "status" to "completed"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Tiers.CurrentPlanClicked(),
            expectedId = "[Visa Tiers] Current Plan Clicked",
            expectedParams = mapOf("source" to "payment_account"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Tiers.ChangePlanClicked(),
            expectedId = "[Visa Tiers] Change Plan Clicked",
            expectedParams = mapOf("source" to "payment_account"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ActivationScreenOpened(
                entryChannel = TangemPayAnalyticsEvents.EntryChannel.BANNER,
                entryPoint = TangemPayEntryPoint.BANNER,
            ),
            expectedId = "[Visa Onboarding] Visa Activation Screen Opened",
            expectedParams = mapOf(
                "entry_intent" to "generic",
                "entry_channel" to "banner",
                "first_product_listed" to "card",
                "Source" to "Banner",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ActivationScreenOpened(
                entryChannel = TangemPayAnalyticsEvents.EntryChannel.DETAILS,
                entryPoint = TangemPayEntryPoint.DETAILS,
            ),
            expectedId = "[Visa Onboarding] Visa Activation Screen Opened",
            expectedParams = mapOf(
                "entry_intent" to "generic",
                "entry_channel" to "details",
                "first_product_listed" to "card",
                "Source" to "Details",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ActivationScreenOpened(
                entryChannel = TangemPayAnalyticsEvents.EntryChannel.DEEPLINK,
                entryPoint = TangemPayEntryPoint.DEEPLINK,
            ),
            expectedId = "[Visa Onboarding] Visa Activation Screen Opened",
            expectedParams = mapOf(
                "entry_intent" to "generic",
                "entry_channel" to "deeplink",
                "first_product_listed" to "card",
                "Source" to "Deeplink",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ActivationScreenOpened(
                entryChannel = TangemPayAnalyticsEvents.EntryChannel.ALL_SERVICES,
                entryPoint = TangemPayEntryPoint.ALL_SERVICES,
            ),
            expectedId = "[Visa Onboarding] Visa Activation Screen Opened",
            expectedParams = mapOf(
                "entry_intent" to "generic",
                "entry_channel" to "all_services",
                "first_product_listed" to "card",
                "Source" to "All Services",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.UsdAccountOnboardingScreenOpened(
                source = AnalyticsParam.ScreensSources.AllServices,
            ),
            expectedId = "[USD Account] Onboarding Screen Opened",
            expectedParams = mapOf("Source" to "All Services"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ActivationScreenOpened(
                entryChannel = null,
                entryPoint = null,
            ),
            expectedId = "[Visa Onboarding] Visa Activation Screen Opened",
            expectedParams = mapOf(
                "entry_intent" to "generic",
                "first_product_listed" to "card",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.GetCardClicked(entryChannel = TangemPayAnalyticsEvents.EntryChannel.DEEPLINK),
            expectedId = "[Visa Onboarding] Button - Visa Get Card",
            expectedParams = mapOf("entry_intent" to "generic", "entry_channel" to "deeplink"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.GetCardClicked(
                entryChannel = TangemPayAnalyticsEvents.EntryChannel.ALL_SERVICES,
            ),
            expectedId = "[Visa Onboarding] Button - Visa Get Card",
            expectedParams = mapOf("entry_intent" to "generic", "entry_channel" to "all_services"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.GetCardClicked(entryChannel = null),
            expectedId = "[Visa Onboarding] Button - Visa Get Card",
            expectedParams = mapOf("entry_intent" to "generic"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ViewTermsClicked(),
            expectedId = "[Visa Onboarding] Button - Visa View Terms",
            expectedParams = mapOf("link" to "terms"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.PermanentBannerShowed(),
            expectedId = "[Visa Onboarding] Visa Permanent Banner Showed",
            expectedParams = mapOf("entry_intent" to "generic", "entry_channel" to "banner"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.PermanentBannerClicked(),
            expectedId = "[Visa Onboarding] Visa Permanent Banner Clicked",
            expectedParams = mapOf("entry_intent" to "generic", "entry_channel" to "banner"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.PermanentButtonShowed(),
            expectedId = "[Visa Onboarding] Visa Permanent Button Showed",
            expectedParams = mapOf("entry_intent" to "generic", "entry_channel" to "details"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.PermanentButtonClicked(),
            expectedId = "[Visa Onboarding] Visa Permanent Button Clicked",
            expectedParams = mapOf("entry_intent" to "generic", "entry_channel" to "details"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Eligibility.EligibilityCheckResult(
                availableProducts = setOf(TangemPayProduct.PAYMENT_ACCOUNT, TangemPayProduct.BANKING_ACCOUNT),
                country = "United States",
                state = "Texas",
            ),
            expectedId = "[VA Onboarding] VA Eligibility Check Result",
            expectedParams = mapOf(
                "result" to "eligible",
                "card_eligible" to "yes",
                "account_eligible" to "yes",
                "country" to "United States",
                "state" to "Texas",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Eligibility.EligibilityCheckResult(
                availableProducts = setOf(TangemPayProduct.PAYMENT_ACCOUNT),
                country = "Germany",
                state = null,
            ),
            expectedId = "[VA Onboarding] VA Eligibility Check Result",
            expectedParams = mapOf(
                "result" to "eligible",
                "card_eligible" to "yes",
                "account_eligible" to "no",
                "country" to "Germany",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Eligibility.EligibilityCheckResult(
                availableProducts = setOf(TangemPayProduct.BANKING_ACCOUNT),
                country = "Germany",
                state = null,
            ),
            expectedId = "[VA Onboarding] VA Eligibility Check Result",
            expectedParams = mapOf(
                "result" to "eligible",
                "card_eligible" to "no",
                "account_eligible" to "yes",
                "country" to "Germany",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Eligibility.EligibilityCheckResult(
                availableProducts = emptySet(),
                country = "Germany",
                state = null,
            ),
            expectedId = "[VA Onboarding] VA Eligibility Check Result",
            expectedParams = mapOf(
                "result" to "not_eligible",
                "card_eligible" to "no",
                "account_eligible" to "no",
                "country" to "Germany",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Tiers.TierSelectionScreenShowed(
                products = TangemPayAnalyticsEvents.ProductSet.CARD_AND_ACCOUNT,
            ),
            expectedId = "[Visa Tiers] Tier Selection Screen Showed",
            expectedParams = mapOf("products" to "card+account", "consent_line_shown" to "no"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Tiers.TierSelectionScreenShowed(products = null),
            expectedId = "[Visa Tiers] Tier Selection Screen Showed",
            expectedParams = mapOf("consent_line_shown" to "no"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Tiers.PlanSelectedClick(
                tierId = "PLUS",
                products = TangemPayAnalyticsEvents.ProductSet.CARD,
                context = TangemPayAnalyticsEvents.Tiers.PlanContext.ONBOARDING,
            ),
            expectedId = "[Visa Tiers] Plan Selected Click",
            expectedParams = mapOf("Plan" to "PLUS", "products" to "card", "context" to "onboarding"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Tiers.PlanSelectedClick(
                tierId = "BASIC",
                products = null,
                context = TangemPayAnalyticsEvents.Tiers.PlanContext.CHANGE_PLAN,
            ),
            expectedId = "[Visa Tiers] Plan Selected Click",
            expectedParams = mapOf("Plan" to "BASIC", "context" to "change_plan"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.Tiers.CancelPlusMoveToBasicClicked(),
            expectedId = "[Visa Tiers] Cancel Plus Move To Basic Clicked",
            expectedParams = mapOf("stage" to "before_deposit"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.VerificationResultReceived(
                availableProducts = setOf(TangemPayProduct.PAYMENT_ACCOUNT, TangemPayProduct.BANKING_ACCOUNT),
            ),
            expectedId = "[Visa Onboarding] Verification Result Received",
            expectedParams = mapOf(
                "products_available" to "card+account",
                "card_available" to "yes",
                "account_available" to "yes",
                "entry_intent" to "generic",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.VerificationResultReceived(availableProducts = emptySet()),
            expectedId = "[Visa Onboarding] Verification Result Received",
            expectedParams = mapOf(
                "products_available" to "none",
                "card_available" to "no",
                "account_available" to "no",
                "entry_intent" to "generic",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.EligibilityRetryScreenOpened(
                stage = TangemPayAnalyticsEvents.EligibilityStage.EARLY_FILTER,
            ),
            expectedId = "[Visa Onboarding] Eligibility Retry Screen Opened",
            expectedParams = mapOf("stage" to "early_filter"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.EligibilityRetryScreenOpened(
                stage = TangemPayAnalyticsEvents.EligibilityStage.AFTER_VERIFICATION,
            ),
            expectedId = "[Visa Onboarding] Eligibility Retry Screen Opened",
            expectedParams = mapOf("stage" to "after_verification"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.WalletSignatureRequested(
                walletType = TangemPayAnalyticsEvents.WalletType.CARD,
            ),
            expectedId = "[Visa Onboarding] Wallet Signature Requested",
            expectedParams = mapOf("wallet_type" to "card"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.WalletSignatureRequested(
                walletType = TangemPayAnalyticsEvents.WalletType.HOT,
            ),
            expectedId = "[Visa Onboarding] Wallet Signature Requested",
            expectedParams = mapOf("wallet_type" to "hot"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.WalletSignatureFinished(
                result = TangemPayAnalyticsEvents.SignatureResult.SIGNED,
                walletType = TangemPayAnalyticsEvents.WalletType.CARD,
            ),
            expectedId = "[Visa Onboarding] Wallet Signature Finished",
            expectedParams = mapOf("result" to "signed", "wallet_type" to "card"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.WalletSignatureFinished(
                result = TangemPayAnalyticsEvents.SignatureResult.CANCELLED,
                walletType = TangemPayAnalyticsEvents.WalletType.HOT,
            ),
            expectedId = "[Visa Onboarding] Wallet Signature Finished",
            expectedParams = mapOf("result" to "cancelled", "wallet_type" to "hot"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.WalletSignatureFinished(
                result = TangemPayAnalyticsEvents.SignatureResult.FAILED,
                walletType = TangemPayAnalyticsEvents.WalletType.CARD,
            ),
            expectedId = "[Visa Onboarding] Wallet Signature Finished",
            expectedParams = mapOf("result" to "failed", "wallet_type" to "card"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.OnboardingOrderCreated(
                availableProducts = setOf(TangemPayProduct.PAYMENT_ACCOUNT, TangemPayProduct.BANKING_ACCOUNT),
                plan = tariffPlan(isBasicTier = false),
            ),
            expectedId = "[Visa Onboarding] Onboarding Order Created",
            expectedParams = mapOf(
                "products" to "card+account",
                "plan" to "plus",
                "order_type" to "onboarding",
                "is_existing_holder" to "no",
                "entry_intent" to "generic",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.OnboardingOrderCreated(
                availableProducts = setOf(TangemPayProduct.PAYMENT_ACCOUNT),
                plan = tariffPlan(isBasicTier = true),
            ),
            expectedId = "[Visa Onboarding] Onboarding Order Created",
            expectedParams = mapOf(
                "products" to "card",
                "plan" to "basic",
                "order_type" to "onboarding",
                "is_existing_holder" to "no",
                "entry_intent" to "generic",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.OnboardingOrderCreated(
                availableProducts = setOf(TangemPayProduct.BANKING_ACCOUNT),
                plan = null,
            ),
            expectedId = "[Visa Onboarding] Onboarding Order Created",
            expectedParams = mapOf(
                "products" to "account",
                "order_type" to "onboarding",
                "is_existing_holder" to "no",
                "entry_intent" to "generic",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.CARD,
                result = TangemPayAnalyticsEvents.ActivationResult.ACTIVE,
                failureReason = null,
                sinceOrder = 30.seconds,
                plan = tariffPlan(isBasicTier = false),
            ),
            expectedId = "[Visa Onboarding] Product Activation Finished",
            expectedParams = mapOf(
                "product" to "card",
                "result" to "active",
                "minutes_since_order" to "<1",
                "plan" to "plus",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.ACCOUNT,
                result = TangemPayAnalyticsEvents.ActivationResult.FAILED,
                failureReason = TangemPayAnalyticsEvents.ActivationFailureReason.ISSUER_REJECTED,
                sinceOrder = 3.minutes,
                plan = null,
            ),
            expectedId = "[Visa Onboarding] Product Activation Finished",
            expectedParams = mapOf(
                "product" to "account",
                "result" to "failed",
                "failure_reason" to "issuer_rejected",
                "minutes_since_order" to "1-5",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.CARD,
                result = TangemPayAnalyticsEvents.ActivationResult.TIMED_OUT,
                failureReason = TangemPayAnalyticsEvents.ActivationFailureReason.PLUS_DEPOSIT_TIMEOUT,
                sinceOrder = 10.minutes,
                plan = tariffPlan(isBasicTier = true),
            ),
            expectedId = "[Visa Onboarding] Product Activation Finished",
            expectedParams = mapOf(
                "product" to "card",
                "result" to "timed_out",
                "failure_reason" to "plus_deposit_timeout",
                "minutes_since_order" to "5-15",
                "plan" to "basic",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.ACCOUNT,
                result = TangemPayAnalyticsEvents.ActivationResult.POLLING_STOPPED,
                failureReason = null,
                sinceOrder = 16.minutes,
                plan = null,
            ),
            expectedId = "[Visa Onboarding] Product Activation Finished",
            expectedParams = mapOf(
                "product" to "account",
                "result" to "polling_stopped",
                "minutes_since_order" to ">15",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.CARD,
                result = TangemPayAnalyticsEvents.ActivationResult.FAILED,
                failureReason = TangemPayAnalyticsEvents.ActivationFailureReason.OTHER,
                sinceOrder = 1.minutes,
                plan = null,
            ),
            expectedId = "[Visa Onboarding] Product Activation Finished",
            expectedParams = mapOf(
                "product" to "card",
                "result" to "failed",
                "failure_reason" to "other",
                "minutes_since_order" to "1-5",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.ACCOUNT,
                result = TangemPayAnalyticsEvents.ActivationResult.FAILED,
                failureReason = TangemPayAnalyticsEvents.ActivationFailureReason.PROVIDER_DECLINED,
                sinceOrder = 2.minutes,
                plan = tariffPlan(isBasicTier = true),
                isEurAccount = true,
            ),
            expectedId = "[Visa Onboarding] Product Activation Finished",
            expectedParams = mapOf(
                "product" to "account",
                "result" to "failed",
                "failure_reason" to "provider_declined",
                "minutes_since_order" to "1-5",
                "plan" to "basic",
                "currency" to "eur",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.ACCOUNT,
                result = TangemPayAnalyticsEvents.ActivationResult.FAILED,
                failureReason = TangemPayAnalyticsEvents.ActivationFailureReason.UNAVAILABLE,
                sinceOrder = 30.seconds,
                plan = null,
                isEurAccount = true,
            ),
            expectedId = "[Visa Onboarding] Product Activation Finished",
            expectedParams = mapOf(
                "product" to "account",
                "result" to "failed",
                "failure_reason" to "unavailable",
                "minutes_since_order" to "<1",
                "currency" to "eur",
            ),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.OnboardingOrderFailed(
                error = TangemPayApiError.CardIssueActiveOrderExists,
                availableProducts = setOf(TangemPayProduct.PAYMENT_ACCOUNT, TangemPayProduct.BANKING_ACCOUNT),
            ),
            expectedId = "[Visa Onboarding] Onboarding Order Failed",
            expectedParams = mapOf("error_code" to "active_order_exists", "products" to "card+account"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.FreezeCardClicked(),
            expectedId = "[Visa Screen] Button - Freeze Card",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.FreezeCardClicked(
                source = TangemPayAnalyticsEvents.FreezeCardClicked.Source.ClosePopup,
            ),
            expectedId = "[Visa Screen] Button - Freeze Card",
            expectedParams = mapOf("Source" to "close_popup"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardClicked(),
            expectedId = "[Visa Card Management] Visa Close Card Clicked",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardClicked(
                source = TangemPayAnalyticsEvents.CloseCardClicked.Source.ActionsMenu,
            ),
            expectedId = "[Visa Card Management] Visa Close Card Clicked",
            expectedParams = mapOf("Source" to "actions_menu"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.SupportEmailCopied(sourceId = "card_screen_menu"),
            expectedId = "[Visa Card Management] Support Email Copied",
            expectedParams = mapOf("Source" to "card_screen_menu"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardConfirmationPopupOpened(),
            expectedId = "[Visa Card Management] Visa Close Card Confirmation Popup Opened",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardConfirmationPopupOpened(
                cardState = TangemPayAnalyticsEvents.CloseCardConfirmationPopupOpened.CardState.Active,
            ),
            expectedId = "[Visa Card Management] Visa Close Card Confirmation Popup Opened",
            expectedParams = mapOf("Card State" to "active"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardConfirmationPopupOpened(
                cardState = TangemPayAnalyticsEvents.CloseCardConfirmationPopupOpened.CardState.Frozen,
            ),
            expectedId = "[Visa Card Management] Visa Close Card Confirmation Popup Opened",
            expectedParams = mapOf("Card State" to "frozen"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardPopupDismissed(
                action = TangemPayAnalyticsEvents.CloseCardPopupDismissed.Action.KeepCard,
            ),
            expectedId = "[Visa Card Management] Visa Close Card Popup Dismissed",
            expectedParams = mapOf("Action" to "keep_card"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardPopupDismissed(
                action = TangemPayAnalyticsEvents.CloseCardPopupDismissed.Action.CloseButton,
            ),
            expectedId = "[Visa Card Management] Visa Close Card Popup Dismissed",
            expectedParams = mapOf("Action" to "close_button"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardResult(
                result = TangemPayAnalyticsEvents.CloseCardResult.Result.Success,
            ),
            expectedId = "[Visa Card Management] Visa Close Card Result",
            expectedParams = mapOf("Result" to "success"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardResult(
                result = TangemPayAnalyticsEvents.CloseCardResult.Result.Error,
            ),
            expectedId = "[Visa Card Management] Visa Close Card Result",
            expectedParams = mapOf("Result" to "error"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardResult(
                result = TangemPayAnalyticsEvents.CloseCardResult.Result.LastCard,
            ),
            expectedId = "[Visa Card Management] Visa Close Card Result",
            expectedParams = mapOf("Result" to "last_card"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardUnavailableShown(),
            expectedId = "[Visa Card Management] Visa Close Card Unavailable Shown",
            expectedParams = mapOf("Reason" to "last_card"),
        ),
        EventModel(
            event = TangemPayAnalyticsEvents.CloseCardErrorDismissed(),
            expectedId = "[Visa Card Management] Visa Close Card Error Dismissed",
            expectedParams = emptyMap(),
        ),
    ) + provideKycEventModels()

    private fun provideKycEventModels(): List<EventModel> {
        val sources = listOf(
            KycSource.ONBOARDING to "onboarding",
            KycSource.REJECTED_SHEET to "rejected_sheet",
            KycSource.IN_PROGRESS_SHEET to "in_progress_sheet",
            KycSource.ROW to "row",
            KycSource.SHEET_MENU to "sheet_menu",
            KycSource.ROW_MENU to "row_menu",
            KycSource.ADDITIONAL_INFO to "additional_info",
            KycSource.REMOVE_ACCOUNT to "remove_account",
        )
        val kycCases = listOf(
            KycCase.DECLINED to "declined",
            KycCase.FINAL_DECLINED to "final_declined",
            KycCase.ISSUER_DECLINED to "issuer_declined",
            KycCase.RETAKE_PHOTO to "retake_photo",
            KycCase.CHECK_ADDRESS to "check_address",
            KycCase.NOT_FINISHED to "not_finished",
            KycCase.NEEDS_FIXING to "needs_fixing",
            KycCase.ON_REVIEW to "on_review",
            KycCase.UNKNOWN to "unknown",
            KycCase.UNKNOWN_LONG to "unknown_long",
            KycCase.TAKING_LONGER to "taking_longer",
            KycCase.REGION_UNAVAILABLE to "region_unavailable",
            KycCase.RESIDENCY to "residency",
            KycCase.CLOSED_WITH_BALANCE to "closed_with_balance",
        )
        val sdkStatuses = listOf(
            KycSdkStatus.NONE to "none",
            KycSdkStatus.INITIAL to "initial",
            KycSdkStatus.INCOMPLETE to "incomplete",
            KycSdkStatus.PENDING to "pending",
            KycSdkStatus.TEMPORARILY_DECLINED to "temporarily_declined",
            KycSdkStatus.FINALLY_REJECTED to "finally_rejected",
            KycSdkStatus.APPROVED to "approved",
            KycSdkStatus.FAILED to "failed",
        )
        val openFailReasons = listOf(
            KycSdkOpenFailReason.TOKEN_FAILED to "token_failed",
            KycSdkOpenFailReason.NETWORK to "network",
            KycSdkOpenFailReason.UNKNOWN to "unknown",
        )
        val closeMethods = listOf(
            KycSheetCloseMethod.CLOSE_BUTTON to "close_button",
            KycSheetCloseMethod.SWIPE to "swipe",
            KycSheetCloseMethod.BACK to "back",
        )

        val flowOpenedPerSource = sources.map { (source, value) ->
            EventModel(
                event = TangemPayAnalyticsEvents.KycFlowOpened(source = source, kycCase = null),
                expectedId = "[Visa Onboarding] Visa KYC Flow Opened",
                expectedParams = mapOf("entry_intent" to "generic", "source" to value),
            )
        }
        val flowOpenedWithCase = EventModel(
            event = TangemPayAnalyticsEvents.KycFlowOpened(
                source = KycSource.REJECTED_SHEET,
                kycCase = KycCase.DECLINED,
            ),
            expectedId = "[Visa Onboarding] Visa KYC Flow Opened",
            expectedParams = mapOf("entry_intent" to "generic", "source" to "rejected_sheet", "kyc_case" to "declined"),
        )
        val sdkClosedPerStatus = sdkStatuses.map { (status, value) ->
            EventModel(
                event = TangemPayAnalyticsEvents.KycSdkClosed(
                    status = status,
                    source = KycSource.ONBOARDING,
                    kycCase = null,
                ),
                expectedId = "[Visa Onboarding] Visa KYC SDK Closed",
                expectedParams = mapOf("status" to value, "source" to "onboarding"),
            )
        }
        val sdkClosedPerSource = sources.map { (source, value) ->
            EventModel(
                event = TangemPayAnalyticsEvents.KycSdkClosed(
                    status = KycSdkStatus.PENDING,
                    source = source,
                    kycCase = null,
                ),
                expectedId = "[Visa Onboarding] Visa KYC SDK Closed",
                expectedParams = mapOf("status" to "pending", "source" to value),
            )
        }
        val sdkClosedWithCase = EventModel(
            event = TangemPayAnalyticsEvents.KycSdkClosed(
                status = KycSdkStatus.PENDING,
                source = KycSource.IN_PROGRESS_SHEET,
                kycCase = KycCase.ON_REVIEW,
            ),
            expectedId = "[Visa Onboarding] Visa KYC SDK Closed",
            expectedParams = mapOf("status" to "pending", "source" to "in_progress_sheet", "kyc_case" to "on_review"),
        )
        val sdkOpenFailedPerReason = openFailReasons.map { (reason, value) ->
            EventModel(
                event = TangemPayAnalyticsEvents.KycSdkOpenFailed(
                    reason = reason,
                    source = KycSource.ADDITIONAL_INFO,
                    kycCase = null,
                ),
                expectedId = "[Visa Onboarding] Visa KYC SDK Open Failed",
                expectedParams = mapOf("reason" to value, "source" to "additional_info"),
            )
        }
        val sdkOpenFailedWithCase = EventModel(
            event = TangemPayAnalyticsEvents.KycSdkOpenFailed(
                reason = KycSdkOpenFailReason.NETWORK,
                source = KycSource.REJECTED_SHEET,
                kycCase = KycCase.DECLINED,
            ),
            expectedId = "[Visa Onboarding] Visa KYC SDK Open Failed",
            expectedParams = mapOf("reason" to "network", "source" to "rejected_sheet", "kyc_case" to "declined"),
        )
        val contactSupportClicked = listOf(
            EventModel(
                event = TangemPayAnalyticsEvents.KycContactSupportClicked(
                    source = KycSource.REJECTED_SHEET,
                    kycCase = KycCase.DECLINED,
                ),
                expectedId = "[Visa Onboarding] Visa KYC Contact Support Clicked",
                expectedParams = mapOf("source" to "rejected_sheet", "kyc_case" to "declined"),
            ),
            EventModel(
                event = TangemPayAnalyticsEvents.KycContactSupportClicked(source = KycSource.ROW_MENU, kycCase = null),
                expectedId = "[Visa Onboarding] Visa KYC Contact Support Clicked",
                expectedParams = mapOf("source" to "row_menu"),
            ),
        )
        val cancelledPerSource = sources.map { (source, value) ->
            EventModel(
                event = TangemPayAnalyticsEvents.KycCancelled(source = source, kycCase = null),
                expectedId = "[Visa Onboarding] Visa KYC Canceled",
                expectedParams = mapOf("source" to value),
            )
        }
        val cancelledWithCase = EventModel(
            event = TangemPayAnalyticsEvents.KycCancelled(source = KycSource.ROW, kycCase = KycCase.REGION_UNAVAILABLE),
            expectedId = "[Visa Onboarding] Visa KYC Canceled",
            expectedParams = mapOf("source" to "row", "kyc_case" to "region_unavailable"),
        )
        val sheetOpenedPerCase = kycCases.map { (kycCase, value) ->
            EventModel(
                event = TangemPayAnalyticsEvents.KycSheetOpened(source = KycSource.ROW, kycCase = kycCase),
                expectedId = "[Visa Onboarding] Visa KYC Sheet Opened",
                expectedParams = mapOf("source" to "row", "kyc_case" to value),
            )
        }
        val sheetClosedPerMethod = closeMethods.map { (closeMethod, value) ->
            EventModel(
                event = TangemPayAnalyticsEvents.KycSheetClosed(kycCase = KycCase.ON_REVIEW, closeMethod = closeMethod),
                expectedId = "[Visa Onboarding] Visa KYC Sheet Closed",
                expectedParams = mapOf("kyc_case" to "on_review", "close_method" to value),
            )
        }
        val menuEvents = listOf(
            EventModel(
                event = TangemPayAnalyticsEvents.KycSheetMenuOpened(kycCase = KycCase.RETAKE_PHOTO),
                expectedId = "[Visa Onboarding] Visa KYC Sheet Menu Opened",
                expectedParams = mapOf("kyc_case" to "retake_photo"),
            ),
            EventModel(
                event = TangemPayAnalyticsEvents.KycRowMenuOpened(kycCase = KycCase.NOT_FINISHED),
                expectedId = "[Visa Onboarding] Visa KYC Row Menu Opened",
                expectedParams = mapOf("kyc_case" to "not_finished"),
            ),
            EventModel(
                event = TangemPayAnalyticsEvents.KycCancelApplicationClicked(
                    source = KycSource.SHEET_MENU,
                    kycCase = KycCase.TAKING_LONGER,
                ),
                expectedId = "[Visa Onboarding] Visa KYC Cancel Application Clicked",
                expectedParams = mapOf("source" to "sheet_menu", "kyc_case" to "taking_longer"),
            ),
            EventModel(
                event = TangemPayAnalyticsEvents.KycHideClicked(
                    source = KycSource.SHEET_MENU,
                    kycCase = KycCase.ISSUER_DECLINED,
                ),
                expectedId = "[Visa Onboarding] Visa KYC Hide Clicked",
                expectedParams = mapOf("source" to "sheet_menu", "kyc_case" to "issuer_declined"),
            ),
        )
        val rejected = EventModel(
            event = TangemPayAnalyticsEvents.KycRejected(),
            expectedId = "[Visa Onboarding] Visa KYC Rejected",
            expectedParams = emptyMap(),
        )

        return flowOpenedPerSource + flowOpenedWithCase + sdkClosedPerStatus + sdkClosedPerSource +
            sdkClosedWithCase + sdkOpenFailedPerReason + sdkOpenFailedWithCase + contactSupportClicked +
            cancelledPerSource + cancelledWithCase + sheetOpenedPerCase + sheetClosedPerMethod + menuEvents + rejected
    }

    private fun provideMinutesBandModels() = listOf(
        MinutesBandModel(sinceOrder = 59.seconds, expectedBand = "<1"),
        MinutesBandModel(sinceOrder = 1.minutes, expectedBand = "1-5"),
        MinutesBandModel(sinceOrder = 4.minutes + 59.seconds, expectedBand = "1-5"),
        MinutesBandModel(sinceOrder = 5.minutes, expectedBand = "5-15"),
        MinutesBandModel(sinceOrder = 15.minutes, expectedBand = "5-15"),
        MinutesBandModel(sinceOrder = 15.minutes + 1.seconds, expectedBand = ">15"),
    )

    private fun provideOrderErrorModels() = listOf(
        OrderErrorModel(error = TangemPayApiError.CardIssueOfferNotAvailable, expectedCode = "not_eligible"),
        OrderErrorModel(error = TangemPayApiError.CustomerIsBlocked, expectedCode = "not_eligible"),
        OrderErrorModel(error = TangemPayApiError.CardIssueActiveOrderExists, expectedCode = "active_order_exists"),
        OrderErrorModel(error = TangemPayApiError.AccountIssueActiveOrderExists, expectedCode = "active_order_exists"),
        OrderErrorModel(error = TangemPayApiError.ProductInstanceIsAlreadyActivated, expectedCode = "already_onboarded"),
        OrderErrorModel(error = TangemPayApiError.ServerUnavailable, expectedCode = "network"),
        OrderErrorModel(error = TangemPayApiError.UnknownWithoutCode, expectedCode = "network"),
        OrderErrorModel(error = TangemPayApiError.Unspecified, expectedCode = "other"),
        OrderErrorModel(error = TangemPayApiError.Unknown(errorCode = 104130100), expectedCode = "other"),
    )

    private fun tariffPlan(isBasicTier: Boolean) = TangemPayTariffPlan(
        id = "plan",
        tierId = if (isBasicTier) "BASIC" else "PLUS",
        isBasicTier = isBasicTier,
        name = "Plan",
        programName = "program",
        descriptionItems = emptyList(),
    )

    private fun provideProductSetModels() = listOf(
        ProductSetModel(
            products = setOf(TangemPayProduct.PAYMENT_ACCOUNT, TangemPayProduct.BANKING_ACCOUNT),
            expectedValue = "card+account",
        ),
        ProductSetModel(products = setOf(TangemPayProduct.PAYMENT_ACCOUNT), expectedValue = "card"),
        ProductSetModel(products = setOf(TangemPayProduct.BANKING_ACCOUNT), expectedValue = "account"),
        ProductSetModel(products = emptySet(), expectedValue = null),
    )
}