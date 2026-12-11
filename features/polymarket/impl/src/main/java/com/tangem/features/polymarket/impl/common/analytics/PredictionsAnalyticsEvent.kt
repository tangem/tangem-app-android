package com.tangem.features.polymarket.impl.common.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon

internal sealed class PredictionsAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = CATEGORY, event = event, params = params) {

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
        category: PredictionsAnalytics.Category,
    ) : PredictionsAnalyticsEvent(
        event = "Event Screen Opened",
        params = mapOf(CATEGORY_PARAM to category.value),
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
    ) : PredictionsAnalyticsEvent(
        event = "Order Result",
        params = buildMap {
            putAll(order.toParams())
            put(PARAM_RESULT, result.value)
            errorCode?.let { put(AnalyticsParam.ERROR_CODE, it.value) }
        },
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
        Buy("Buy"),
        Sell("Sell"),
    }

    enum class OrderSource(val value: String) {
        Feed("Feed"),
        Search("Search"),
        EventDetails("Event Details"),
        PositionDetails("Position Details"),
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

    data class OrderOrigin(
        val source: OrderSource,
        val category: Category,
    ) {
        companion object {
            val Search: OrderOrigin = OrderOrigin(
                source = OrderSource.Search,
                category = Category.None,
            )

            val PositionDetails: OrderOrigin = OrderOrigin(
                source = OrderSource.PositionDetails,
                category = Category.None,
            )

            fun feed(category: Category): OrderOrigin = OrderOrigin(
                source = OrderSource.Feed,
                category = category,
            )

            fun eventDetails(category: Category): OrderOrigin = OrderOrigin(
                source = OrderSource.EventDetails,
                category = category,
            )
        }
    }

    data class Order(
        val action: OrderAction,
        val origin: OrderOrigin,
    ) {
        fun toParams(): Map<String, String> = mapOf(
            ACTION to action.value,
            AnalyticsParam.SOURCE to origin.source.value,
            CATEGORY_PARAM to origin.category.value,
        )
    }
}

private const val CATEGORY_PARAM = "Category"
private const val ACTION = "Action"
private const val REASON = "Reason"