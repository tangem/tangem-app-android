package com.tangem.core.ui.components.currency.icon

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import arrow.core.Either
import com.tangem.core.ui.R
import com.tangem.core.ui.components.account.AccountIconSize
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.account.MoneyAccountCurrency

/**
 * Represents the various states an icon can be in.
 *
 * [REDACTED_TODO_COMMENT]
 */
@Immutable
sealed class CurrencyIconState {

    abstract val isGrayscale: Boolean
    abstract val shouldShowCustomBadge: Boolean
    abstract val topBadgeIconResId: Int?

    /**
     * Represents a coin icon.
     *
     * @property url The URL where the coin icon can be fetched from. May be `null` if not found.
     * @property fallbackResId The drawable resource ID to be used as a fallback if the URL is not available.
     * @property isGrayscale Specifies whether to show the icon in grayscale.
     * @property shouldShowCustomBadge Specifies whether to show the custom token badge.
     */
    data class CoinIcon(
        val url: String?,
        @DrawableRes val fallbackResId: Int,
        override val isGrayscale: Boolean,
        override val shouldShowCustomBadge: Boolean,
    ) : CurrencyIconState() {

        override val topBadgeIconResId: Int? = null
    }

    /**
     * Represents a token icon.
     *
     * @property url The URL where the token icon can be fetched from. May be `null` if not found.
     * @property topBadgeIconResId The drawable resource ID for the network badge. May be `null`.
     * @property isGrayscale Specifies whether to show the icon in grayscale.
     * @property shouldShowCustomBadge Specifies whether to show the custom token badge.
     * @property fallbackTint The color to be used for tinting the fallback icon.
     * @property fallbackBackground The background color to be used for the fallback icon.
     */
    data class TokenIcon(
        val url: String?,
        @DrawableRes override val topBadgeIconResId: Int?,
        override val isGrayscale: Boolean,
        override val shouldShowCustomBadge: Boolean,
        val fallbackTint: Color,
        val fallbackBackground: Color,
    ) : CurrencyIconState()

    /**
     * Represents a custom token icon.
     *
     * @property tint The color to be used for tinting the icon.
     * @property background The background color to be used for the icon.
     * @property topBadgeIconResId The drawable resource ID for the network badge.
     * @property isGrayscale Specifies whether to show the icon in grayscale.
     * @property shouldShowCustomBadge Specifies whether to show the custom token badge.
     */
    data class CustomTokenIcon(
        val tint: Color,
        val background: Color,
        @DrawableRes override val topBadgeIconResId: Int,
        override val isGrayscale: Boolean,
        override val shouldShowCustomBadge: Boolean = true,
    ) : CurrencyIconState()

    /**
     * Represents a fiat icon.
     *
     * @property url The URL where the fiat icon can be fetched from. May be `null` if not found.
     * @property fallbackResId The drawable resource ID to be used as a fallback if the URL is not available.
     */
    data class FiatIcon(
        val url: String?,
        @DrawableRes val fallbackResId: Int,
    ) : CurrencyIconState() {
        override val isGrayscale: Boolean = false
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
    }

    data class PaymentAccount(val size: AccountIconSize = AccountIconSize.Default) : CurrencyIconState() {
        override val isGrayscale: Boolean = false
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
    }

    data class PredictionAccount(val size: AccountIconSize = AccountIconSize.Default) : CurrencyIconState() {
        override val isGrayscale: Boolean = false
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
    }

    data class CollectiblesAccount(val size: AccountIconSize = AccountIconSize.Default) : CurrencyIconState() {
        override val isGrayscale: Boolean = false
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
    }

    data class MoneyAccount(
        val currency: MoneyAccountCurrency,
        val size: AccountIconSize = AccountIconSize.Default,
    ) : CurrencyIconState() {
        override val isGrayscale: Boolean = false
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
    }

    @Immutable
    sealed class CryptoPortfolio : CurrencyIconState() {
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
        abstract val color: Color
        abstract val size: AccountIconSize

        /** Whether the account has a pending operation awaiting the user's signature (e.g. a joint-account co-sign) */
        abstract val hasPendingOperation: Boolean

        data class Icon(
            internal val icon: Either<Int, ImageVector>,
            override val color: Color,
            override val isGrayscale: Boolean,
            override val size: AccountIconSize = AccountIconSize.Default,
            override val hasPendingOperation: Boolean = false,
        ) : CryptoPortfolio() {

            constructor(
                @DrawableRes resId: Int,
                color: Color,
                isGrayscale: Boolean,
                size: AccountIconSize = AccountIconSize.Default,
                hasPendingOperation: Boolean = false,
            ) : this(Either.Left(resId), color, isGrayscale, size, hasPendingOperation)

            constructor(
                imageVector: ImageVector,
                color: Color,
                isGrayscale: Boolean,
                size: AccountIconSize = AccountIconSize.Default,
                hasPendingOperation: Boolean = false,
            ) : this(Either.Right(imageVector), color, isGrayscale, size, hasPendingOperation)

            @Composable
            fun imageVector(): ImageVector = icon.fold(
                ifLeft = { resId -> ImageVector.vectorResource(resId) },
                ifRight = { it },
            )
        }

        data class Letter(
            val char: TextReference,
            override val color: Color,
            override val isGrayscale: Boolean,
            override val size: AccountIconSize = AccountIconSize.Default,
            override val hasPendingOperation: Boolean = false,
        ) : CryptoPortfolio()
    }

    data object Loading : CurrencyIconState() {
        override val isGrayscale: Boolean = false
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
    }

    data object Locked : CurrencyIconState() {
        override val isGrayscale: Boolean = false
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
    }

    data class Empty(
        @DrawableRes val resId: Int = R.drawable.ic_empty_64,
    ) : CurrencyIconState() {
        override val isGrayscale: Boolean = true
        override val shouldShowCustomBadge: Boolean = false
        override val topBadgeIconResId: Int? = null
    }

    fun copySealed(
        isGrayscale: Boolean = this.isGrayscale,
        showCustomBadge: Boolean = this.shouldShowCustomBadge,
        topBadgeIconResId: Int? = this.topBadgeIconResId,
    ): CurrencyIconState = when (this) {
        is CoinIcon -> copy(
            isGrayscale = isGrayscale,
            shouldShowCustomBadge = showCustomBadge,
        )
        is CustomTokenIcon -> copy(
            isGrayscale = isGrayscale,
            shouldShowCustomBadge = showCustomBadge,
            topBadgeIconResId = topBadgeIconResId ?: this.topBadgeIconResId,
        )
        is TokenIcon -> copy(
            isGrayscale = isGrayscale,
            shouldShowCustomBadge = showCustomBadge,
            topBadgeIconResId = topBadgeIconResId,
        )
        is CryptoPortfolio.Icon -> copy(
            isGrayscale = isGrayscale,
        )
        is CryptoPortfolio.Letter -> copy(
            isGrayscale = isGrayscale,
        )
        is PaymentAccount,
        is PredictionAccount,
        is CollectiblesAccount,
        is MoneyAccount,
        is Loading,
        is Locked,
        is Empty,
        is FiatIcon,
        -> this
    }
}