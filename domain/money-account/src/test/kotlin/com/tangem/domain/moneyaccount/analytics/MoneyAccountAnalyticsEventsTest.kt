package com.tangem.domain.moneyaccount.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.TangemPayTariffPlan
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.AccountState
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.ActionRequiredKind
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.AddFundsMethod
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.AmountBand
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.AmountErrorReason
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.BalanceBand
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.DepositCurrency
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.DepositRail
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckResult
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckScreen
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckWaitBand
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientType
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.SendMethod
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.ProductSet
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.NoticeState
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.tangempay.MockBankCredentials
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal class MoneyAccountAnalyticsEventsTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CashAccountEvents {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN cash account event WHEN created THEN id and params match the spec`(model: EventModel) {
            // Act
            val event = model.event

            // Assert
            assertThat(event.id).isEqualTo(model.expectedId)
            assertThat(event.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountScreenOpened(
                    accountState = AccountState.ACTIVE,
                    balanceBand = BalanceBand.FROM_100_TO_1K,
                    currency = "USD",
                    additionalVerificationNotice = NoticeState.NOT_SHOWN,
                ),
                expectedId = "[Cash Account] Account Screen Opened",
                expectedParams = mapOf(
                    "account_state" to "active",
                    "balance_band" to "100-1k",
                    "yield_enabled" to "no",
                    "currency" to "USD",
                    "additional_verification_notice" to "not_shown",
                ),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountScreenOpened(
                    accountState = AccountState.CLOSED,
                    balanceBand = null,
                    currency = null,
                    additionalVerificationNotice = NoticeState.NOT_SHOWN,
                ),
                expectedId = "[Cash Account] Account Screen Opened",
                expectedParams = mapOf(
                    "account_state" to "closed",
                    "yield_enabled" to "no",
                    "additional_verification_notice" to "not_shown",
                ),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountScreenOpened(
                    accountState = AccountState.ACTIVE,
                    balanceBand = BalanceBand.FROM_100_TO_1K,
                    currency = "USD",
                    additionalVerificationNotice = NoticeState.SHOWN,
                ),
                expectedId = "[Cash Account] Account Screen Opened",
                expectedParams = mapOf(
                    "account_state" to "active",
                    "balance_band" to "100-1k",
                    "yield_enabled" to "no",
                    "currency" to "USD",
                    "additional_verification_notice" to "shown",
                ),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OpenAccountScreenOpened(
                    currency = MoneyAccountCurrency.EUR,
                    plan = tariffPlan(isBasicTier = false),
                    products = ProductSet.CARD_AND_ACCOUNT,
                ),
                expectedId = "[Cash Account] Open Account Screen Opened",
                expectedParams = mapOf(
                    "currency" to "eur",
                    "plan" to "plus",
                    "products" to "card+account",
                ),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OpenAccountScreenOpened(
                    currency = MoneyAccountCurrency.EUR,
                    plan = tariffPlan(isBasicTier = true),
                    products = ProductSet.CARD,
                ),
                expectedId = "[Cash Account] Open Account Screen Opened",
                expectedParams = mapOf(
                    "currency" to "eur",
                    "plan" to "basic",
                    "products" to "card",
                ),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OpenAccountScreenOpened(
                    currency = MoneyAccountCurrency.EUR,
                    plan = null,
                    products = null,
                ),
                expectedId = "[Cash Account] Open Account Screen Opened",
                expectedParams = mapOf("currency" to "eur"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OpenAccountScreenOpened(
                    currency = MoneyAccountCurrency.USD,
                    plan = tariffPlan(isBasicTier = true),
                    products = ProductSet.CARD,
                ),
                expectedId = "[Cash Account] Open Account Screen Opened",
                expectedParams = mapOf(
                    "currency" to "usd",
                    "plan" to "basic",
                    "products" to "card",
                ),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountTermsScreenOpened(currency = MoneyAccountCurrency.EUR),
                expectedId = "[Cash Account] Account Terms Screen Opened",
                expectedParams = mapOf("currency" to "eur"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountTermsScreenOpened(currency = MoneyAccountCurrency.USD),
                expectedId = "[Cash Account] Account Terms Screen Opened",
                expectedParams = mapOf("currency" to "usd"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountActionRequiredShown(
                    currency = MoneyAccountCurrency.EUR,
                    kind = ActionRequiredKind.INFORMATION,
                ),
                expectedId = "[Cash Account] Account Action Required Shown",
                expectedParams = mapOf("currency" to "eur", "kind" to "information"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountActionRequiredShown(
                    currency = MoneyAccountCurrency.EUR,
                    kind = ActionRequiredKind.ADDRESS_PROOF,
                ),
                expectedId = "[Cash Account] Account Action Required Shown",
                expectedParams = mapOf("currency" to "eur", "kind" to "address_proof"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountVerifiedScreenOpened(currency = MoneyAccountCurrency.EUR),
                expectedId = "[Cash Account] Account Verified Screen Opened",
                expectedParams = mapOf("currency" to "eur"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AddFundsClicked(),
                expectedId = "[Cash Account] Button - Add Funds",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.SendClicked(),
                expectedId = "[Cash Account] Button - Send",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountMenuClicked(),
                expectedId = "[Cash Account] Button - Account Menu",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.SupportClicked(),
                expectedId = "[Cash Account] Button - Support",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.BalanceErrorBannerShown(),
                expectedId = "[Cash Account] Balance Error Banner Shown",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AddFundsScreenOpened(),
                expectedId = "[Cash Account] Add Funds Screen Opened",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = DepositCurrency.USD),
                expectedId = "[Cash Account] Add Funds Bank Details Shown",
                expectedParams = mapOf("currency" to "usd"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = DepositCurrency.MXN),
                expectedId = "[Cash Account] Add Funds Bank Details Shown",
                expectedParams = mapOf("currency" to "mxn"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = DepositCurrency.EUR),
                expectedId = "[Cash Account] Add Funds Bank Details Shown",
                expectedParams = mapOf("currency" to "eur"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AddFundsBankDetailsShown(currency = null),
                expectedId = "[Cash Account] Add Funds Bank Details Shown",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(
                    currency = DepositCurrency.USD,
                    rail = DepositRail.ACH_WIRE,
                ),
                expectedId = "[Cash Account] Account Details Screen Opened",
                expectedParams = mapOf("route_state" to "active", "currency" to "usd", "rail" to "ach_wire"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(
                    currency = DepositCurrency.MXN,
                    rail = DepositRail.SPEI,
                ),
                expectedId = "[Cash Account] Account Details Screen Opened",
                expectedParams = mapOf("route_state" to "active", "currency" to "mxn", "rail" to "spei"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(
                    currency = DepositCurrency.EUR,
                    rail = DepositRail.SEPA,
                ),
                expectedId = "[Cash Account] Account Details Screen Opened",
                expectedParams = mapOf("route_state" to "active", "currency" to "eur", "rail" to "sepa"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsFieldCopied(
                    field = "routing_number",
                    currency = DepositCurrency.USD,
                ),
                expectedId = "[Cash Account] Details Field Copied",
                expectedParams = mapOf("field" to "routing_number", "currency" to "usd"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsFieldCopied(field = "clabe", currency = DepositCurrency.MXN),
                expectedId = "[Cash Account] Details Field Copied",
                expectedParams = mapOf("field" to "clabe", "currency" to "mxn"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsFieldCopied(field = "iban", currency = DepositCurrency.EUR),
                expectedId = "[Cash Account] Details Field Copied",
                expectedParams = mapOf("field" to "iban", "currency" to "eur"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsShared(currency = DepositCurrency.MXN),
                expectedId = "[Cash Account] Details Shared",
                expectedParams = mapOf("currency" to "mxn"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsShared(currency = DepositCurrency.EUR),
                expectedId = "[Cash Account] Details Shared",
                expectedParams = mapOf("currency" to "eur"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.AccountDetailsScreenOpened(currency = null, rail = null),
                expectedId = "[Cash Account] Account Details Screen Opened",
                expectedParams = mapOf("route_state" to "active"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsFieldCopied(field = "routing_number", currency = null),
                expectedId = "[Cash Account] Details Field Copied",
                expectedParams = mapOf("field" to "routing_number"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsShared(currency = null),
                expectedId = "[Cash Account] Details Shared",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsLoadFailed(),
                expectedId = "[Cash Account] Details Load Failed",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsRetryTapped(),
                expectedId = "[Cash Account] Details Retry Tapped",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.DetailsErrorSupportTapped(),
                expectedId = "[Cash Account] Details Error Support Tapped",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AddFundsMethodSelected {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN add funds method WHEN event created THEN method and currency params match the spec`(
            model: MethodModel,
        ) {
            // Act
            val event = MoneyAccountAnalyticsEvents.AddFundsMethodSelected(
                method = model.method,
                currency = model.currency,
            )

            // Assert
            assertThat(event.id).isEqualTo("[Cash Account] Add Funds Method Selected")
            assertThat(event.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            MethodModel(
                method = AddFundsMethod.WALLET,
                currency = null,
                expectedParams = mapOf("method" to "wallet"),
            ),
            MethodModel(
                method = AddFundsMethod.EXTERNAL_WALLET,
                currency = null,
                expectedParams = mapOf("method" to "external_wallet"),
            ),
            MethodModel(
                method = AddFundsMethod.BANK_TRANSFER,
                currency = null,
                expectedParams = mapOf("method" to "bank_transfer"),
            ),
            MethodModel(
                method = AddFundsMethod.BANK_TRANSFER,
                currency = DepositCurrency.USD,
                expectedParams = mapOf("method" to "bank_transfer", "currency" to "usd"),
            ),
            MethodModel(
                method = AddFundsMethod.BANK_TRANSFER,
                currency = DepositCurrency.MXN,
                expectedParams = mapOf("method" to "bank_transfer", "currency" to "mxn"),
            ),
            MethodModel(
                method = AddFundsMethod.BANK_TRANSFER,
                currency = DepositCurrency.EUR,
                expectedParams = mapOf("method" to "bank_transfer", "currency" to "eur"),
            ),
            MethodModel(
                method = AddFundsMethod.WALLET,
                currency = DepositCurrency.USD,
                expectedParams = mapOf("method" to "wallet"),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TransferEvents {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN VA Transfer event WHEN created THEN id and params match the spec`(model: EventModel) {
            // Act
            val event = model.event

            // Assert
            assertThat(event.id).isEqualTo(model.expectedId)
            assertThat(event.params).isEqualTo(model.expectedParams)
        }

        private fun provideTestModels() = listOf(
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientSelected(rail = BankRail.ACH),
                expectedId = "[VA Transfer] VA Offramp Recipient Selected",
                expectedParams = mapOf("rail" to "ach"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientSelected(rail = BankRail.WIRE),
                expectedId = "[VA Transfer] VA Offramp Recipient Selected",
                expectedParams = mapOf("rail" to "wire"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientSelected(rail = BankRail.SPEI),
                expectedId = "[VA Transfer] VA Offramp Recipient Selected",
                expectedParams = mapOf("rail" to "spei"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientSelected(rail = BankRail.SEPA),
                expectedId = "[VA Transfer] VA Offramp Recipient Selected",
                expectedParams = mapOf("rail" to "sepa"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientSelected(rail = null),
                expectedId = "[VA Transfer] VA Offramp Recipient Selected",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpAmountScreenOpened(rail = null),
                expectedId = "[VA Transfer] VA Offramp Amount Screen Opened",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpAmountScreenOpened(rail = BankRail.SPEI),
                expectedId = "[VA Transfer] VA Offramp Amount Screen Opened",
                expectedParams = mapOf("rail" to "spei"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpAmountScreenOpened(rail = BankRail.SEPA),
                expectedId = "[VA Transfer] VA Offramp Amount Screen Opened",
                expectedParams = mapOf("rail" to "sepa"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpAmountErrorShown(
                    rail = BankRail.SEPA,
                    reason = AmountErrorReason.BELOW_MINIMUM,
                ),
                expectedId = "[VA Transfer] VA Offramp Amount Error Shown",
                expectedParams = mapOf("rail" to "sepa", "reason" to "below_minimum"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpConfirmationScreenOpened(rail = BankRail.WIRE),
                expectedId = "[VA Transfer] VA Offramp Confirmation Screen Opened",
                expectedParams = mapOf("rail" to "wire"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpConfirmationScreenOpened(rail = null),
                expectedId = "[VA Transfer] VA Offramp Confirmation Screen Opened",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientTransferConfirmed(rail = BankRail.SPEI),
                expectedId = "[VA Transfer] VA Offramp Recipient Transfer Confirmed",
                expectedParams = mapOf("rail" to "spei"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientTransferConfirmed(rail = null),
                expectedId = "[VA Transfer] VA Offramp Recipient Transfer Confirmed",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientFormOpened(
                    rail = BankRail.SPEI,
                    recipientType = RecipientType.OWN,
                ),
                expectedId = "[VA Transfer] VA Offramp Recipient Form Opened",
                expectedParams = mapOf("rail" to "spei", "recipient_type" to "own"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientFormOpened(
                    rail = BankRail.ACH,
                    recipientType = RecipientType.SOMEONE_ELSE,
                ),
                expectedId = "[VA Transfer] VA Offramp Recipient Form Opened",
                expectedParams = mapOf("rail" to "ach", "recipient_type" to "someone_else"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientSaved(
                    rail = BankRail.WIRE,
                    recipientType = RecipientType.BUSINESS,
                ),
                expectedId = "[VA Transfer] VA Offramp Recipient Saved",
                expectedParams = mapOf("rail" to "wire", "recipient_type" to "business"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientSaveFailed(
                    rail = BankRail.SPEI,
                    errorCode = 104_160_164,
                ),
                expectedId = "[VA Transfer] VA Offramp Recipient Save Failed",
                expectedParams = mapOf("rail" to "spei", "error_code" to "104160164"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpRecipientSaveFailed(rail = BankRail.ACH, errorCode = null),
                expectedId = "[VA Transfer] VA Offramp Recipient Save Failed",
                expectedParams = mapOf("rail" to "ach"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpQuoteShown(
                    rail = BankRail.SPEI,
                    amountBand = AmountBand.FROM_100_TO_1K,
                ),
                expectedId = "[VA Transfer] VA Offramp Quote Shown",
                expectedParams = mapOf("rail" to "spei", "amount_band" to "100-1k"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.OfframpQuoteShown(
                    rail = BankRail.SPEI,
                    amountBand = AmountBand.UNDER_10,
                ),
                expectedId = "[VA Transfer] VA Offramp Quote Shown",
                expectedParams = mapOf("rail" to "spei", "amount_band" to "<10"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.SendConfirmed(
                    amountBand = AmountBand.FROM_10_TO_100,
                    method = SendMethod.BANK_TRANSFER_SPEI,
                ),
                expectedId = "[VA Transfer] VA Send Confirmed",
                expectedParams = mapOf("amount_band" to "10-100", "method" to "bank_transfer_spei"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.SendFailed(
                    errorCode = 104_120_100,
                    method = SendMethod.BANK_TRANSFER_SPEI,
                ),
                expectedId = "[VA Transfer] VA Send failed",
                expectedParams = mapOf("error_code" to "104120100", "method" to "bank_transfer_spei"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.SendFailed(errorCode = null, method = null),
                expectedId = "[VA Transfer] VA Send failed",
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.SendSucceeded(method = SendMethod.BANK_TRANSFER_WIRE),
                expectedId = "[VA Transfer] VA Send succesfull",
                expectedParams = mapOf("method" to "bank_transfer_wire"),
            ),
            EventModel(
                event = MoneyAccountAnalyticsEvents.SendSucceeded(method = null),
                expectedId = "[VA Transfer] VA Send succesfull",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RecipientCheckFinished {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN check outcome WHEN event created THEN id and params match the spec`(model: RecipientCheckModel) {
            // Act
            val event = MoneyAccountAnalyticsEvents.OfframpRecipientCheckFinished(
                orderId = "order-1",
                rail = BankRail.SEPA,
                result = model.result,
                shownOn = model.shownOn,
                waitBand = model.waitBand,
            )

            // Assert
            assertThat(event.id).isEqualTo("[VA Transfer] VA Offramp Recipient Check Finished")
            assertThat(event.params).isEqualTo(model.expectedParams)
        }

        @Test
        fun `GIVEN one order read on both places WHEN events created THEN they share one one-time id`() {
            // Act
            val onWaitScreen = recipientCheckFinished(orderId = "order-1", shownOn = RecipientCheckScreen.WAIT_SCREEN)
            val onBanner = recipientCheckFinished(orderId = "order-1", shownOn = RecipientCheckScreen.BANNER)
            val otherOrder = recipientCheckFinished(orderId = "order-2", shownOn = RecipientCheckScreen.BANNER)

            // Assert
            assertThat(onBanner.oneTimeEventId).isEqualTo(onWaitScreen.oneTimeEventId)
            assertThat(otherOrder.oneTimeEventId).isNotEqualTo(onWaitScreen.oneTimeEventId)
        }

        private fun recipientCheckFinished(orderId: String, shownOn: RecipientCheckScreen) =
            MoneyAccountAnalyticsEvents.OfframpRecipientCheckFinished(
                orderId = orderId,
                rail = BankRail.SEPA,
                result = RecipientCheckResult.READY,
                shownOn = shownOn,
                waitBand = RecipientCheckWaitBand.UNDER_30_SECONDS,
            )

        private fun provideTestModels() = listOf(
            RecipientCheckModel(
                result = RecipientCheckResult.READY,
                shownOn = RecipientCheckScreen.WAIT_SCREEN,
                waitBand = RecipientCheckWaitBand.UNDER_30_SECONDS,
                expectedParams = mapOf(
                    "rail" to "sepa",
                    "result" to "ready",
                    "shown_on" to "wait_screen",
                    "wait_band" to "<30s",
                ),
            ),
            RecipientCheckModel(
                result = RecipientCheckResult.READY,
                shownOn = RecipientCheckScreen.BANNER,
                waitBand = RecipientCheckWaitBand.FROM_1_HOUR_TO_24_HOURS,
                expectedParams = mapOf(
                    "rail" to "sepa",
                    "result" to "ready",
                    "shown_on" to "banner",
                    "wait_band" to "1h-24h",
                ),
            ),
            RecipientCheckModel(
                result = RecipientCheckResult.REFUSED,
                shownOn = RecipientCheckScreen.WAIT_SCREEN,
                waitBand = RecipientCheckWaitBand.FROM_30_SECONDS_TO_1_HOUR,
                expectedParams = mapOf(
                    "rail" to "sepa",
                    "result" to "refused",
                    "shown_on" to "wait_screen",
                    "wait_band" to "30s-1h",
                    "reason" to "unspecified",
                ),
            ),
            RecipientCheckModel(
                result = RecipientCheckResult.REFUSED,
                shownOn = RecipientCheckScreen.BANNER,
                waitBand = RecipientCheckWaitBand.OVER_24_HOURS,
                expectedParams = mapOf(
                    "rail" to "sepa",
                    "result" to "refused",
                    "shown_on" to "banner",
                    "wait_band" to ">24h",
                    "reason" to "unspecified",
                ),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RecipientCheckWaitBandOf {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wait for the check WHEN band picked THEN band value matches the spec`(model: WaitBandModel) {
            // Act
            val actual = RecipientCheckWaitBand.of(model.wait)

            // Assert
            assertThat(actual.value).isEqualTo(model.expectedValue)
        }

        private fun provideTestModels() = listOf(
            WaitBandModel(wait = (-5).seconds, expectedValue = "<30s"),
            WaitBandModel(wait = 29.seconds, expectedValue = "<30s"),
            WaitBandModel(wait = 30.seconds, expectedValue = "30s-1h"),
            WaitBandModel(wait = 59.minutes, expectedValue = "30s-1h"),
            WaitBandModel(wait = 1.hours, expectedValue = "1h-24h"),
            WaitBandModel(wait = 24.hours, expectedValue = "1h-24h"),
            WaitBandModel(wait = 24.hours + 1.seconds, expectedValue = ">24h"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AmountErrorShown {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN amount error reason WHEN event created THEN reason param matches the spec`(model: ReasonModel) {
            // Act
            val event = MoneyAccountAnalyticsEvents.OfframpAmountErrorShown(rail = BankRail.SPEI, reason = model.reason)

            // Assert
            assertThat(event.id).isEqualTo("[VA Transfer] VA Offramp Amount Error Shown")
            assertThat(event.params).isEqualTo(mapOf("rail" to "spei", "reason" to model.expectedValue))
        }

        private fun provideTestModels() = listOf(
            ReasonModel(reason = AmountErrorReason.BELOW_MINIMUM, expectedValue = "below_minimum"),
            ReasonModel(reason = AmountErrorReason.ABOVE_BALANCE, expectedValue = "above_balance"),
            ReasonModel(reason = AmountErrorReason.QUOTE_UNAVAILABLE, expectedValue = "quote_unavailable"),
            ReasonModel(reason = AmountErrorReason.QUOTE_EXPIRED, expectedValue = "quote_expired"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DepositRouteOf {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN bank route WHEN currency and rail picked THEN values match the spec`(model: RouteModel) {
            // Act
            val currency = DepositCurrency.of(model.credentials)
            val rail = DepositRail.of(model.credentials)

            // Assert
            assertThat(currency.value to rail.value).isEqualTo(model.expectedCurrency to model.expectedRail)
        }

        @ParameterizedTest
        @MethodSource("provideRouteListModels")
        fun `GIVEN bank routes WHEN single currency picked THEN it is the one currency or none`(model: RouteListModel) {
            // Act
            val currency = DepositCurrency.singleOf(model.credentials)

            // Assert
            assertThat(currency?.value).isEqualTo(model.expectedCurrency)
        }

        private fun provideTestModels() = listOf(
            RouteModel(credentials = ACH, expectedCurrency = "usd", expectedRail = "ach_wire"),
            RouteModel(credentials = WIRE, expectedCurrency = "usd", expectedRail = "ach_wire"),
            RouteModel(credentials = SPEI, expectedCurrency = "mxn", expectedRail = "spei"),
            RouteModel(credentials = SEPA, expectedCurrency = "eur", expectedRail = "sepa"),
        )

        private fun provideRouteListModels() = listOf(
            RouteListModel(credentials = listOf(ACH), expectedCurrency = "usd"),
            RouteListModel(credentials = listOf(ACH, WIRE), expectedCurrency = "usd"),
            RouteListModel(credentials = listOf(SPEI), expectedCurrency = "mxn"),
            RouteListModel(credentials = listOf(SEPA), expectedCurrency = "eur"),
            RouteListModel(credentials = listOf(ACH, SPEI), expectedCurrency = null),
            RouteListModel(credentials = listOf(ACH, SEPA), expectedCurrency = null),
            RouteListModel(credentials = emptyList(), expectedCurrency = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SendMethodOf {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN rail WHEN send method picked THEN method value matches the spec`(model: SendMethodModel) {
            // Act
            val method = SendMethod.of(model.rail)

            // Assert
            assertThat(method.value).isEqualTo(model.expectedValue)
        }

        private fun provideTestModels() = listOf(
            SendMethodModel(rail = BankRail.ACH, expectedValue = "bank_transfer_ach"),
            SendMethodModel(rail = BankRail.WIRE, expectedValue = "bank_transfer_wire"),
            SendMethodModel(rail = BankRail.SPEI, expectedValue = "bank_transfer_spei"),
            SendMethodModel(rail = BankRail.SEPA, expectedValue = "bank_transfer_sepa"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AmountBandOf {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN withdrawal amount WHEN band picked THEN band value matches the spec`(model: BandModel) {
            // Act
            val band = AmountBand.of(model.amount)

            // Assert
            assertThat(band.value).isEqualTo(model.expectedValue)
        }

        private fun provideTestModels() = listOf(
            BandModel(amount = BigDecimal("0.01"), expectedValue = "<10"),
            BandModel(amount = BigDecimal("9.99"), expectedValue = "<10"),
            BandModel(amount = BigDecimal("10"), expectedValue = "10-100"),
            BandModel(amount = BigDecimal("99.99"), expectedValue = "10-100"),
            BandModel(amount = BigDecimal("100"), expectedValue = "100-1k"),
            BandModel(amount = BigDecimal("1000"), expectedValue = "100-1k"),
            BandModel(amount = BigDecimal("1000.01"), expectedValue = ">1k"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BalanceBandOf {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN balance WHEN band picked THEN band value matches the spec`(model: BandModel) {
            // Act
            val band = BalanceBand.of(model.amount)

            // Assert
            assertThat(band.value).isEqualTo(model.expectedValue)
        }

        private fun provideTestModels() = listOf(
            BandModel(amount = BigDecimal.ZERO, expectedValue = "0"),
            BandModel(amount = BigDecimal("0.01"), expectedValue = "<100"),
            BandModel(amount = BigDecimal("99.99"), expectedValue = "<100"),
            BandModel(amount = BigDecimal("100"), expectedValue = "100-1k"),
            BandModel(amount = BigDecimal("999.99"), expectedValue = "100-1k"),
            BandModel(amount = BigDecimal("1000"), expectedValue = "1k-10k"),
            BandModel(amount = BigDecimal("10000"), expectedValue = "1k-10k"),
            BandModel(amount = BigDecimal("10000.01"), expectedValue = ">10k"),
        )
    }

    private fun tariffPlan(isBasicTier: Boolean) = TangemPayTariffPlan(
        id = "plan",
        tierId = if (isBasicTier) "BASIC" else "PLUS",
        isBasicTier = isBasicTier,
        name = "Plan",
        programName = "program",
        descriptionItems = emptyList(),
    )

    data class EventModel(
        val event: MoneyAccountAnalyticsEvents,
        val expectedId: String,
        val expectedParams: Map<String, String> = emptyMap(),
    )

    data class MethodModel(
        val method: AddFundsMethod,
        val currency: DepositCurrency?,
        val expectedParams: Map<String, String>,
    )

    data class ReasonModel(val reason: AmountErrorReason, val expectedValue: String)

    data class RecipientCheckModel(
        val result: RecipientCheckResult,
        val shownOn: RecipientCheckScreen,
        val waitBand: RecipientCheckWaitBand,
        val expectedParams: Map<String, String>,
    )

    data class WaitBandModel(val wait: Duration, val expectedValue: String)

    data class SendMethodModel(val rail: BankRail, val expectedValue: String)

    data class RouteModel(val credentials: BankCredentials, val expectedCurrency: String, val expectedRail: String)

    data class RouteListModel(val credentials: List<BankCredentials>, val expectedCurrency: String?)

    private companion object {
        val ACH = MockBankCredentials.bankCredentials(rail = "ACH")
        val WIRE = MockBankCredentials.bankCredentials(rail = "WIRE")
        val SPEI = MockBankCredentials.speiBankCredentials()
        val SEPA = MockBankCredentials.sepaBankCredentials()
    }

    data class BandModel(val amount: BigDecimal, val expectedValue: String)
}