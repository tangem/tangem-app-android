package com.tangem.features.polymarket.impl.common.analytics

import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.domain.polymarket.model.PolymarketNewAccountAllowance
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM

internal fun PolymarketCategory?.toAnalyticsCategory(): PredictionsAnalytics.Category {
    if (this == null) return PredictionsAnalytics.Category.None
    val icon = icon ?: return PredictionsAnalytics.Category.Unknown
    return PredictionsAnalytics.Category(value = icon.toAnalyticsName())
}

@Suppress("CyclomaticComplexMethod")
internal fun PolymarketCategoryIcon.toAnalyticsName(): String = when (this) {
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
}

internal fun PolymarketNewAccountAllowance.toAccountSetupAnalyticsEvent():
    PredictionsAnalyticsEvent.AccountSetupResult? {
    return when (this) {
        PolymarketNewAccountAllowance.ALLOWED -> null
        PolymarketNewAccountAllowance.REGION_BLOCKED -> PredictionsAnalyticsEvent.AccountSetupResult(
            result = PredictionsAnalytics.AccountSetupResult.RegionBlocked,
        )
        PolymarketNewAccountAllowance.UNDETERMINED -> PredictionsAnalyticsEvent.AccountSetupResult(
            result = PredictionsAnalytics.AccountSetupResult.Failed,
            errorCode = PredictionsAnalytics.AccountSetupErrorCode.RegionUnknown,
        )
    }
}

internal fun PolymarketOnboardingProgress.toAccountSetupAnalyticsEvent():
    PredictionsAnalyticsEvent.AccountSetupResult? {
    return when (this) {
        PolymarketOnboardingProgress.AwaitingSignature,
        is PolymarketOnboardingProgress.Working,
        -> null
        is PolymarketOnboardingProgress.Ready -> PredictionsAnalyticsEvent.AccountSetupResult(
            result = PredictionsAnalytics.AccountSetupResult.Success,
            account = if (isNewAccount) {
                PredictionsAnalytics.Account.New
            } else {
                PredictionsAnalytics.Account.Restored
            },
        )
        is PolymarketOnboardingProgress.Failed -> error.toAccountSetupAnalyticsEvent()
    }
}

internal fun PolymarketOnboardingError.toAccountSetupAnalyticsEvent(): PredictionsAnalyticsEvent.AccountSetupResult =
    if (this is PolymarketOnboardingError.Signing && cause == PolymarketSigningError.UserCancelled) {
        PredictionsAnalyticsEvent.AccountSetupResult(
            result = PredictionsAnalytics.AccountSetupResult.Canceled,
        )
    } else {
        PredictionsAnalyticsEvent.AccountSetupResult(
            result = PredictionsAnalytics.AccountSetupResult.Failed,
            errorCode = toAnalyticsErrorCode(),
        )
    }

private fun PolymarketOnboardingError.toAnalyticsErrorCode(): PredictionsAnalytics.AccountSetupErrorCode = when (this) {
    is PolymarketOnboardingError.Signing -> when (cause) {
        PolymarketSigningError.NotDerived,
        PolymarketSigningError.MissingWallet,
        PolymarketSigningError.DerivationUnsupported,
        -> PredictionsAnalytics.AccountSetupErrorCode.Derivation
        PolymarketSigningError.CardError,
        PolymarketSigningError.Unknown,
        is PolymarketSigningError.SessionKey,
        PolymarketSigningError.UserCancelled,
        -> PredictionsAnalytics.AccountSetupErrorCode.Signing
    }
    is PolymarketOnboardingError.Wallet,
    PolymarketOnboardingError.Network,
    -> PredictionsAnalytics.AccountSetupErrorCode.ServerError
    is PolymarketOnboardingError.Auth -> PredictionsAnalytics.AccountSetupErrorCode.Credentials
    is PolymarketOnboardingError.AddressMismatch -> PredictionsAnalytics.AccountSetupErrorCode.AddressMismatch
    PolymarketOnboardingError.DeploymentFailed -> PredictionsAnalytics.AccountSetupErrorCode.DeploymentFailed
    PolymarketOnboardingError.ApprovalsFailed -> PredictionsAnalytics.AccountSetupErrorCode.ApprovalsFailed
    PolymarketOnboardingError.Unknown -> PredictionsAnalytics.AccountSetupErrorCode.Unknown
}

internal fun PredictionOrderSide.toAnalyticsAction(): PredictionsAnalytics.OrderAction = when (this) {
    PredictionOrderSide.BUY -> PredictionsAnalytics.OrderAction.Buy
    PredictionOrderSide.SELL -> PredictionsAnalytics.OrderAction.Sell
}

internal fun PlaceResultUM.toOrderResultAnalyticsEvent(
    order: PredictionsAnalytics.Order,
): PredictionsAnalyticsEvent.OrderResult = PredictionsAnalyticsEvent.OrderResult(
    order = order,
    result = when (this) {
        is PlaceResultUM.Filled -> PredictionsAnalytics.OrderResult.Filled
        is PlaceResultUM.PartiallyFilled -> PredictionsAnalytics.OrderResult.PartiallyFilled
        is PlaceResultUM.NotFilled -> PredictionsAnalytics.OrderResult.NotFilled
        is PlaceResultUM.StillProcessing -> PredictionsAnalytics.OrderResult.Processing
    },
)

internal fun PredictionOrderFailure.toOrderResultAnalyticsEvent(
    order: PredictionsAnalytics.Order,
): PredictionsAnalyticsEvent.OrderResult =
    if (this is PredictionOrderFailure.Signing && error == PolymarketSigningError.UserCancelled) {
        PredictionsAnalyticsEvent.OrderResult(
            order = order,
            result = PredictionsAnalytics.OrderResult.Canceled,
        )
    } else {
        PredictionsAnalyticsEvent.OrderResult(
            order = order,
            result = PredictionsAnalytics.OrderResult.Failed,
            errorCode = PredictionsAnalytics.OrderErrorCode.NotSent,
        )
    }

internal fun PredictionPlaceOrderError.toOrderResultAnalyticsEvent(
    order: PredictionsAnalytics.Order,
): PredictionsAnalyticsEvent.OrderResult = when (this) {
    is PredictionPlaceOrderError.NoLiquidity -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.NotFilled,
    )
    is PredictionPlaceOrderError.Rejected -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.Failed,
        errorCode = PredictionsAnalytics.OrderErrorCode.Rejected,
    )
    is PredictionPlaceOrderError.NotSent,
    PredictionPlaceOrderError.NoConnection,
    -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.Failed,
        errorCode = PredictionsAnalytics.OrderErrorCode.NotSent,
    )
    is PredictionPlaceOrderError.Unauthorized,
    is PredictionPlaceOrderError.SessionKeyRefused,
    is PredictionPlaceOrderError.Ambiguous,
    PredictionPlaceOrderError.MarketClosed,
    -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.Failed,
        errorCode = PredictionsAnalytics.OrderErrorCode.Unknown,
    )
}