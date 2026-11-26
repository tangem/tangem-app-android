package com.tangem.features.send.api.subcomponents.feeSelector.params

import arrow.core.Either
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents
import com.tangem.features.send.api.subcomponents.feeSelector.callbacks.FeeSelectorModelCallback
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM

sealed class FeeSelectorParams {
    abstract val state: FeeSelectorUM
    abstract val userWalletId: UserWalletId
    abstract val onLoadFeeExtended: (suspend (CryptoCurrencyStatus?) -> Either<GetFeeError, TransactionFeeExtended>)?
    abstract val onLoadFee: suspend () -> Either<GetFeeError, TransactionFee>
    abstract val onDisableCustomFee: () -> Boolean
    abstract val cryptoCurrencyStatus: CryptoCurrencyStatus
    abstract val feeCryptoCurrencyStatus: CryptoCurrencyStatus
    abstract val feeStateConfiguration: FeeStateConfiguration
    abstract val feeDisplaySource: FeeDisplaySource
    abstract val analyticsCategoryName: String
    abstract val analyticsSendSource: CommonSendAnalyticEvents.CommonSendSource
    abstract val shouldShowOnlySpeedOption: Boolean

    /**
     * Whether this flow wires the Tron gasless loader. Only the send flow does; the rest quote fees
     * through the EVM gasless machinery, which cannot sponsor a Tron transfer.
     */
    abstract val isTronGaslessSupported: Boolean

    /**
     * The coin's transaction is a contract call that sends no value, so Smart Gas can relay it and gasless fee tokens
     * are offered for a coin too. A plain coin transfer carries its amount as value and never gets them.
     */
    abstract val isGaslessForCoinAllowed: Boolean

    /**
     * Asks whether a third party can pay the network fee for the quoted transaction. Called with the fee the user would
     * pay; null for flows that never offer it.
     */
    abstract val onLoadSponsoredFee: (suspend (TransactionFee) -> SponsoredFeeAvailability)?

    /**
     * The user's earlier pick between the sponsored fee (true) and the coin (false), for a host that recreates the
     * selector and must not lose it. Null when there was none.
     */
    open val isSmartGasInitiallyPicked: Boolean? get() = null

    data class FeeSelectorBlockParams(
        override val state: FeeSelectorUM,
        override val userWalletId: UserWalletId,
        override val onLoadFeeExtended: (
            suspend (CryptoCurrencyStatus?) -> Either<GetFeeError, TransactionFeeExtended>
        )? = null,
        override val onLoadFee: suspend () -> Either<GetFeeError, TransactionFee>,
        override val cryptoCurrencyStatus: CryptoCurrencyStatus,
        override val feeCryptoCurrencyStatus: CryptoCurrencyStatus,
        override val feeStateConfiguration: FeeStateConfiguration,
        override val feeDisplaySource: FeeDisplaySource,
        override val analyticsCategoryName: String,
        override val analyticsSendSource: CommonSendAnalyticEvents.CommonSendSource,
        override val shouldShowOnlySpeedOption: Boolean = false,
        override val isTronGaslessSupported: Boolean = false,
        override val isGaslessForCoinAllowed: Boolean = false,
        override val onLoadSponsoredFee: (suspend (TransactionFee) -> SponsoredFeeAvailability)? = null,
        override val onDisableCustomFee: () -> Boolean = { false },
        override val isSmartGasInitiallyPicked: Boolean? = null,
        val bottomSheetShown: (Boolean) -> Unit = {},
        val blockAppearance: BlockAppearance = BlockAppearance.Default,
    ) : FeeSelectorParams()

    data class FeeSelectorDetailsParams(
        override val state: FeeSelectorUM,
        override val userWalletId: UserWalletId,
        override val onLoadFeeExtended: (
            suspend (CryptoCurrencyStatus?) -> Either<GetFeeError, TransactionFeeExtended>
        )? = null,
        override val onLoadFee: suspend () -> Either<GetFeeError, TransactionFee>,
        override val cryptoCurrencyStatus: CryptoCurrencyStatus,
        override val feeCryptoCurrencyStatus: CryptoCurrencyStatus,
        override val feeStateConfiguration: FeeStateConfiguration,
        override val feeDisplaySource: FeeDisplaySource,
        override val analyticsCategoryName: String,
        override val analyticsSendSource: CommonSendAnalyticEvents.CommonSendSource,
        override val shouldShowOnlySpeedOption: Boolean = false,
        override val isTronGaslessSupported: Boolean = false,
        override val isGaslessForCoinAllowed: Boolean = false,
        override val onLoadSponsoredFee: (suspend (TransactionFee) -> SponsoredFeeAvailability)? = null,
        override val onDisableCustomFee: () -> Boolean = { false },
        val callback: FeeSelectorModelCallback,
        /**
         * Opens straight on the fee token list and returns the picked token through [callback] at once, for hosts
         * that quote the fee in it themselves. Applies only where gasless fee tokens are offered.
         */
        val shouldShowOnlyTokenOption: Boolean = false,
        /** Token this transaction puts into Yield Mode, offered for the fee although its module is not active yet. */
        val enteringYieldTokenId: CryptoCurrency.ID? = null,
    ) : FeeSelectorParams()

    sealed class FeeStateConfiguration {
        data object None : FeeStateConfiguration()
        data class Suggestion(val title: TextReference, val fee: Fee) : FeeStateConfiguration()

        data object ExcludeLow : FeeStateConfiguration()
    }

    enum class FeeDisplaySource {
        Screen,
        BottomSheet,
    }

    /**
     * [Plain] drops the fee icon and the block's own background, for hosts that draw the card themselves.
     * [Row] is the DS3 card, rounded by the block itself so the host passes no clip.
     * [IconRow] is the DS3 row with the fee icon and no background or shape, for hosts that place it in their own card.
     */
    enum class BlockAppearance {
        Default,
        Plain,
        Row,
        IconRow,
    }
}