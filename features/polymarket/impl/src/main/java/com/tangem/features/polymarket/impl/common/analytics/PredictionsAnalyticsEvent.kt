package com.tangem.features.polymarket.impl.common.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import java.math.BigDecimal
import java.math.RoundingMode

internal sealed class PredictionsAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
    numericParams: Map<String, Double> = emptyMap(),
) : AnalyticsEvent(category = CATEGORY, event = event, params = params, numericParams = numericParams) {

    class WelcomeScreenOpened(
        source: PredictionsAnalytics.EntrySource,
    ) : PredictionsAnalyticsEvent(
        event = "Welcome Screen Opened",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )

    /** Welcome shown before a wallet is chosen, which [WelcomeScreenOpened] stands for once a wallet is known. */
    class OnboardingScreenOpened(
        source: AnalyticsParam.ScreensSources?,
    ) : PredictionsAnalyticsEvent(
        event = "Onboarding Screen Opened",
        params = buildMap {
            source?.let { put(AnalyticsParam.SOURCE, it.value) }
        },
    )

    class AccountSetupResult(
        result: PredictionsAnalytics.AccountSetupResult,
        account: PredictionsAnalytics.Account? = null,
        errorCode: PredictionsAnalytics.AccountSetupErrorCode? = null,
    ) : PredictionsAnalyticsEvent(
        event = "Account Setup Result",
        params = buildMap {
            put(PARAM_RESULT, result.value)
            account?.let { put(PARAM_ACCOUNT, it.value) }
            errorCode?.let { put(AnalyticsParam.ERROR_CODE, it.value) }
        },
    )

    class MainScreenOpened(
        source: PredictionsAnalytics.EntrySource,
    ) : PredictionsAnalyticsEvent(
        event = "Main Screen Opened",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )

    class EventScreenOpened(
        origin: PredictionsAnalytics.Origin,
        event: PredictionsAnalytics.EventProperties,
    ) : PredictionsAnalyticsEvent(
        event = "Event Screen Opened",
        params = buildMap {
            putAll(origin.toParams())
            putAll(event.toParams())
        },
    )

    class OrderScreenOpened(
        order: PredictionsAnalytics.Order,
    ) : PredictionsAnalyticsEvent(
        event = "Order Screen Opened",
        params = order.toParams(),
    )

    class OrderResult(
        order: PredictionsAnalytics.Order,
        result: PredictionsAnalytics.OrderResult,
        errorCode: PredictionsAnalytics.OrderErrorCode? = null,
        amounts: PredictionsAnalytics.OrderAmounts? = null,
    ) : PredictionsAnalyticsEvent(
        event = "Order Result",
        params = buildMap {
            putAll(order.toParams())
            put(PARAM_RESULT, result.value)
            errorCode?.let { put(AnalyticsParam.ERROR_CODE, it.value) }
        },
        numericParams = amounts?.toNumericParams().orEmpty(),
    )

    class ButtonAddFunds : PredictionsAnalyticsEvent(event = "Button - Add Funds")

    class ButtonWithdraw(
        state: PredictionsAnalytics.WithdrawState,
        reason: PredictionsAnalytics.WithdrawReason? = null,
    ) : PredictionsAnalyticsEvent(
        event = "Button - Withdraw",
        params = buildMap {
            put(AnalyticsParam.STATE, state.value)
            reason?.let { put(REASON, it.value) }
        },
    )

    private companion object {
        const val CATEGORY = "Predictions"
        const val PARAM_RESULT = "Result"
        const val PARAM_ACCOUNT = "Account"
    }
}

internal object PredictionsAnalytics {

    enum class EntrySource(val value: String) {
        TangemFeed("Tangem Feed"),
        AllServices("All Services"),
        AccountRow("Account Row"),
        Deeplink("Deeplink"),
        Onboarding("Onboarding"),
        Other("Other"),
    }

    enum class AccountSetupResult(val value: String) {
        Success("Success"),
        Pending("Pending"),
        Canceled("Canceled"),
        RegionBlocked("Region Blocked"),
        Failed("Failed"),
    }

    enum class Account(val value: String) {
        New("New"),
        Restored("Restored"),
    }

    enum class AccountSetupErrorCode(val value: String) {
        Derivation("Derivation"),
        Signing("Signing"),
        ServerError("Server Error"),
        AddressMismatch("Address Mismatch"),
        RegionUnknown("Region Unknown"),
        WalletIdTaken("Wallet Id Taken"),
        Credentials("Credentials"),
        DeploymentFailed("Deployment Failed"),
        ApprovalsFailed("Approvals Failed"),
        Unknown("Unknown"),
    }

    enum class OrderAction(val value: String) {
        Open("Open"),
        Close("Close"),
    }

    enum class Source(val value: String) {
        Discovery("Discovery"),
        CategoryScreen("Category Screen (See all)"),
        Search("Search"),
        EventDetails("Event Details"),
        PositionDetails("Position Details"),
        Activity("Activity"),
        Other("Other"),
    }

    enum class OrderResult(val value: String) {
        Filled("Filled"),
        PartiallyFilled("Partially Filled"),
        NotFilled("Not Filled"),
        Processing("Processing"),
        Canceled("Canceled"),
        Failed("Failed"),
    }

    enum class OrderErrorCode(val value: String) {
        Rejected("Rejected"),
        NotSent("Not Sent"),
        QuoteExpired("Quote Expired"),
        Unknown("Unknown"),
    }

    enum class WithdrawState(val value: String) {
        Available("Available"),
        Unavailable("Unavailable"),
    }

    enum class WithdrawReason(val value: String) {
        EmptyBalance("Empty Balance"),
        BelowMinimum("Below Minimum"),
        WithdrawalInProgress("Withdrawal In Progress"),
        BalanceUnavailable("Balance Unavailable"),
        AccountUnavailable("Account Unavailable"),
        MinimumUnknown("Minimum Unknown"),
    }

    @JvmInline
    value class Category private constructor(val value: String) {
        companion object {
            val None = Category(value = "None")
            val Unknown = Category(value = "Unknown")

            fun from(category: PolymarketCategory?): Category {
                if (category == null) return None
                val icon = category.icon ?: return Unknown
                return from(icon)
            }

            @Suppress("CyclomaticComplexMethod")
            fun from(icon: PolymarketCategoryIcon): Category = Category(
                value = when (icon) {
                    PolymarketCategoryIcon.WORLD -> "World"
                    PolymarketCategoryIcon.GEOPOLITICS -> "Geopolitics"
                    PolymarketCategoryIcon.ELECTIONS -> "Elections"
                    PolymarketCategoryIcon.SOCCER -> "Soccer"
                    PolymarketCategoryIcon.NBA -> "NBA"
                    PolymarketCategoryIcon.NFL -> "NFL"
                    PolymarketCategoryIcon.HOCKEY -> "Hockey"
                    PolymarketCategoryIcon.TENNIS -> "Tennis"
                    PolymarketCategoryIcon.FORMULA_1 -> "Formula 1"
                    PolymarketCategoryIcon.TECH -> "Tech"
                    PolymarketCategoryIcon.ECONOMY -> "Economy"
                    PolymarketCategoryIcon.MENTIONS -> "Mentions"
                    PolymarketCategoryIcon.TRENDING -> "Trending"
                    PolymarketCategoryIcon.NEW -> "New"
                    PolymarketCategoryIcon.POLITICS -> "Politics"
                    PolymarketCategoryIcon.SPORTS -> "Sports"
                    PolymarketCategoryIcon.ESPORTS -> "Esports"
                    PolymarketCategoryIcon.CULTURE -> "Culture"
                    PolymarketCategoryIcon.WEATHER -> "Weather"
                    PolymarketCategoryIcon.FINANCE -> "Finance"
                    PolymarketCategoryIcon.CRYPTO -> "Crypto"
                },
            )
        }
    }

    data class Origin(
        val source: Source,
        val category: Category,
    ) {
        fun toParams(): Map<String, String> = mapOf(
            AnalyticsParam.SOURCE to source.value,
            CATEGORY_PARAM to category.value,
        )

        companion object {
            val Search: Origin = Origin(source = Source.Search, category = Category.None)
            val PositionDetails: Origin = Origin(source = Source.PositionDetails, category = Category.None)
            val Activity: Origin = Origin(source = Source.Activity, category = Category.None)
            val Other: Origin = Origin(source = Source.Other, category = Category.None)

            fun discovery(category: Category): Origin = Origin(source = Source.Discovery, category = category)

            fun categoryScreen(category: Category): Origin = Origin(source = Source.CategoryScreen, category = category)

            fun eventDetails(category: Category): Origin = Origin(source = Source.EventDetails, category = category)
        }
    }

    data class EventProperties(
        val id: String? = null,
        val slug: String? = null,
        val type: String? = null,
    ) {
        fun toParams(): Map<String, String> = buildMap {
            id?.trim()?.takeIf(String::isNotEmpty)?.let { put(EVENT_ID_PARAM, it) }
            slug?.trim()?.takeIf(String::isNotEmpty)?.let { put(EVENT_SLUG_PARAM, it) }
            put(EVENT_TYPE_PARAM, type?.trim()?.takeIf(String::isNotEmpty) ?: UNKNOWN_TYPE)
        }

        companion object {
            const val UNKNOWN_TYPE = "Unknown"

            val Empty: EventProperties = EventProperties()

            fun from(event: PolymarketEvent): EventProperties = EventProperties(
                id = event.id,
                slug = event.slug,
                type = event.eventType,
            )

            fun from(event: PolymarketSoccerEvent): EventProperties = EventProperties(
                id = event.id,
                slug = event.slug,
                type = event.sport.value,
            )
        }
    }

    data class Order(
        val action: OrderAction,
        val origin: Origin,
        val event: EventProperties = EventProperties.Empty,
    ) {
        fun toParams(): Map<String, String> = buildMap {
            put(ACTION, action.value)
            putAll(origin.toParams())
            putAll(event.toParams())
        }
    }

    data class OrderAmounts(
        val amountUsd: BigDecimal,
        val toWinUsd: BigDecimal? = null,
    ) {
        fun toNumericParams(): Map<String, Double> = buildMap {
            put(AMOUNT_USD_PARAM, roundUsd(amountUsd))
            toWinUsd?.let { put(TO_WIN_USD_PARAM, roundUsd(it)) }
        }

        companion object {
            private const val USD_SCALE = 2

            fun from(quote: PredictionOrderQuote, action: OrderAction): OrderAmounts = OrderAmounts(
                amountUsd = quote.total,
                toWinUsd = quote.expectedExecutionAmount.takeIf { action == OrderAction.Open },
            )

            private fun roundUsd(amount: BigDecimal): Double =
                amount.setScale(USD_SCALE, RoundingMode.HALF_UP).toDouble()
        }
    }
}

private const val CATEGORY_PARAM = "Category"
private const val ACTION = "Action"
private const val REASON = "Reason"
private const val EVENT_ID_PARAM = "Event ID"
private const val EVENT_SLUG_PARAM = "Event Slug"
private const val EVENT_TYPE_PARAM = "Event Type"
private const val AMOUNT_USD_PARAM = "Amount USD"
private const val TO_WIN_USD_PARAM = "To Win USD"