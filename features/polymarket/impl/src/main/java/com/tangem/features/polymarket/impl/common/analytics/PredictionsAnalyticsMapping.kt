package com.tangem.features.polymarket.impl.common.analytics

import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.polymarket.interactor.PredictionSubmitOrderError
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketNewAccountAllowance
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.impl.main.model.PredictionWithdrawAvailability
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM
import java.math.BigDecimal

internal fun PolymarketEntrySource.toAnalyticsEntrySource(): PredictionsAnalytics.EntrySource = when (this) {
    PolymarketEntrySource.TANGEM_FEED -> PredictionsAnalytics.EntrySource.TangemFeed
    PolymarketEntrySource.ALL_SERVICES -> PredictionsAnalytics.EntrySource.AllServices
    PolymarketEntrySource.ACCOUNT_ROW -> PredictionsAnalytics.EntrySource.AccountRow
    PolymarketEntrySource.DEEPLINK -> PredictionsAnalytics.EntrySource.Deeplink
    PolymarketEntrySource.OTHER -> PredictionsAnalytics.EntrySource.Other
}

internal fun PolymarketCategory?.toAnalyticsCategory(): PredictionsAnalytics.Category =
    PredictionsAnalytics.Category.from(this)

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
    if (this is PolymarketOnboardingError.Signing && cause.isUserCancelled()) {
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
    is PolymarketOnboardingError.Auth -> if (cause == PolymarketAuthError.Network) {
        PredictionsAnalytics.AccountSetupErrorCode.ServerError
    } else {
        PredictionsAnalytics.AccountSetupErrorCode.Credentials
    }
    is PolymarketOnboardingError.AddressMismatch -> PredictionsAnalytics.AccountSetupErrorCode.AddressMismatch
    PolymarketOnboardingError.DeploymentFailed -> PredictionsAnalytics.AccountSetupErrorCode.DeploymentFailed
    PolymarketOnboardingError.ApprovalsFailed -> PredictionsAnalytics.AccountSetupErrorCode.ApprovalsFailed
    is PolymarketOnboardingError.WalletBusy,
    PolymarketOnboardingError.Unknown,
    -> PredictionsAnalytics.AccountSetupErrorCode.Unknown
}

internal fun PredictionOrderSide.toAnalyticsAction(): PredictionsAnalytics.OrderAction = when (this) {
    PredictionOrderSide.BUY -> PredictionsAnalytics.OrderAction.Open
    PredictionOrderSide.SELL -> PredictionsAnalytics.OrderAction.Close
}

internal fun PlaceResultUM.toOrderResultAnalyticsEvent(
    order: PredictionsAnalytics.Order,
    quote: PredictionOrderQuote,
): PredictionsAnalyticsEvent.OrderResult = PredictionsAnalyticsEvent.OrderResult(
    order = order,
    result = when (this) {
        is PlaceResultUM.Filled -> PredictionsAnalytics.OrderResult.Filled
        is PlaceResultUM.PartiallyFilled -> PredictionsAnalytics.OrderResult.PartiallyFilled
        is PlaceResultUM.NotFilled -> PredictionsAnalytics.OrderResult.NotFilled
        is PlaceResultUM.StillProcessing -> PredictionsAnalytics.OrderResult.Processing
    },
    amounts = PredictionsAnalytics.OrderAmounts.from(quote = quote, action = order.action),
)

internal fun PredictionSubmitOrderError.toOrderResultAnalyticsEvent(
    order: PredictionsAnalytics.Order,
    quote: PredictionOrderQuote,
): PredictionsAnalyticsEvent.OrderResult? = when (this) {
    is PredictionSubmitOrderError.NotSigned -> failure.toOrderResultAnalyticsEvent(order = order)
    is PredictionSubmitOrderError.NotPlaced -> error.toOrderResultAnalyticsEvent(order = order, quote = quote)
    PredictionSubmitOrderError.SessionKeyUnavailable,
    is PredictionSubmitOrderError.Unanswered,
    -> null
    PredictionSubmitOrderError.MarketClosed -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.Failed,
        errorCode = PredictionsAnalytics.OrderErrorCode.Unknown,
    )
}

internal fun PredictionOrderFailure.toOrderResultAnalyticsEvent(
    order: PredictionsAnalytics.Order,
): PredictionsAnalyticsEvent.OrderResult = if (this is PredictionOrderFailure.Signing && error.isUserCancelled()) {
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
    quote: PredictionOrderQuote,
): PredictionsAnalyticsEvent.OrderResult = when (this) {
    is PredictionPlaceOrderError.NoLiquidity -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.NotFilled,
        amounts = PredictionsAnalytics.OrderAmounts.from(quote = quote, action = order.action),
    )
    is PredictionPlaceOrderError.Ambiguous -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.Processing,
        amounts = PredictionsAnalytics.OrderAmounts.from(quote = quote, action = order.action),
    )
    is PredictionPlaceOrderError.Rejected,
    is PredictionPlaceOrderError.InsufficientBalance,
    -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.Failed,
        errorCode = PredictionsAnalytics.OrderErrorCode.Rejected,
        amounts = PredictionsAnalytics.OrderAmounts.from(quote = quote, action = order.action),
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
    PredictionPlaceOrderError.MarketClosed,
    -> PredictionsAnalyticsEvent.OrderResult(
        order = order,
        result = PredictionsAnalytics.OrderResult.Failed,
        errorCode = PredictionsAnalytics.OrderErrorCode.Unknown,
    )
}

internal fun toWithdrawAnalyticsEvent(
    status: PredictionAccountStatusValue.Active?,
    withdraw: PredictionWithdrawAvailability.State,
): PredictionsAnalyticsEvent.ButtonWithdraw? = when {
    withdraw == PredictionWithdrawAvailability.State.LOADING -> null
    withdraw == PredictionWithdrawAvailability.State.UNAVAILABLE -> PredictionsAnalyticsEvent.ButtonWithdraw(
        state = PredictionsAnalytics.WithdrawState.Unavailable,
        reason = PredictionsAnalytics.WithdrawReason.AccountUnavailable,
    )
    status == null -> PredictionsAnalyticsEvent.ButtonWithdraw(
        state = PredictionsAnalytics.WithdrawState.Unavailable,
        reason = PredictionsAnalytics.WithdrawReason.BalanceUnavailable,
    )
    status.balance <= BigDecimal.ZERO -> PredictionsAnalyticsEvent.ButtonWithdraw(
        state = PredictionsAnalytics.WithdrawState.Unavailable,
        reason = PredictionsAnalytics.WithdrawReason.EmptyBalance,
    )
    else -> PredictionsAnalyticsEvent.ButtonWithdraw(
        state = PredictionsAnalytics.WithdrawState.Available,
    )
}

internal fun PolymarketSigningError.isUserCancelled(): Boolean = when (this) {
    PolymarketSigningError.UserCancelled -> true
    is PolymarketSigningError.SessionKey ->
        (error as? PolymarketSessionKeyError.SigningFailed)?.cause?.isUserCancelled() == true
    else -> false
}