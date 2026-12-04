package com.tangem.features.earn.lending.impl.product

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_lightning_20
import com.tangem.domain.models.StatusSource
import com.tangem.features.earn.lending.impl.provider.LendingDepositGate
import com.tangem.features.earn.lending.impl.provider.LendingProvider
import com.tangem.features.earn.lending.impl.supplier.LendingAssetState
import com.tangem.features.earn.product.api.product.EarnActionItem
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnBlockAction
import com.tangem.features.earn.product.api.product.EarnLimits
import com.tangem.features.earn.product.api.product.EarnPosition
import com.tangem.features.earn.product.api.product.EarnPositionState
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnRisk
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnRowKind
import com.tangem.features.earn.product.api.product.EarnTextBlock
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.product.detailsRow
import com.tangem.features.earn.product.api.rate.formatEarnPercent
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.Withdraw
import java.math.BigDecimal

internal class LendingStateMapper(private val provider: LendingProvider) {

    private val performanceFeeText = provider.performanceFee.formatEarnPercent()

    private val details = listOf(
        EarnRisk.Low.detailsRow(),
        EarnRow(
            label = resourceReference(R.string.earn_product_details_protocol),
            value = EarnValue.Link(text = provider.info.title, url = provider.websiteUrl),
            kind = EarnRowKind.Protocol,
        ),
        infoRow(
            label = resourceReference(R.string.earn_product_details_withdrawals),
            value = EarnValue.Text(resourceReference(R.string.earn_product_details_usually_instant)),
            info = resourceReference(R.string.earn_product_details_lending_withdrawals_info),
            kind = EarnRowKind.Withdrawals,
        ),
        infoRow(
            label = resourceReference(R.string.earn_product_details_performance_fee),
            value = EarnValue.Text(
                resourceReference(R.string.earn_product_details_performance_fee_value, wrappedList(performanceFeeText)),
            ),
            info = resourceReference(
                R.string.earn_product_details_performance_fee_info,
                wrappedList(performanceFeeText),
            ),
            kind = EarnRowKind.PerformanceFee,
        ),
    )

    private val updateRequiredBlock = EarnBlock(reason = resourceReference(R.string.lending_update_app_message))

    fun map(state: LendingAssetState?): EarnProductState {
        val market = state?.market ?: return EarnProductState.Unavailable
        val rate = market.rate
        if (rate == null) {
            val isWaiting = market.deposit == LendingDepositGate.Loading || market.rateSource == StatusSource.CACHE
            return if (isWaiting) EarnProductState.Loading else EarnProductState.Unavailable
        }

        val position = market.position
        return EarnProductState.Ready(
            rate = rate,
            description = resourceReference(R.string.earn_yield_picker_lending_description),
            projection = provider.projectionOf(rate.fraction),
            benefits = BENEFITS,
            details = details,
            // Any amount above zero is accepted: the screen checks it against the balance and the network fee
            limits = EarnLimits(minDeposit = BigDecimal.ZERO, remainingCap = null),
            apyPeriods = provider.apyPeriods,
            primary = primaryOf(state),
            secondary = if (position != null) listOf(withdrawOf(state)) else emptyList(),
            freshness = null,
            position = positionOf(state),
        )
    }

    private fun primaryOf(state: LendingAssetState): EarnActionItem = EarnActionItem(
        action = Deposit(),
        block = depositBlock(state),
        label = if (state.market.position != null) {
            resourceReference(R.string.common_add_funds)
        } else {
            resourceReference(R.string.eth_yield_start_earning)
        },
    )

    private fun withdrawOf(state: LendingAssetState): EarnActionItem =
        EarnActionItem(action = WITHDRAW, block = withdrawBlock(state))

    private fun depositBlock(state: LendingAssetState): EarnBlock? = when {
        state.hasPendingTx -> PENDING_BLOCK
        state.market.deposit.isDepositBlocked -> updateRequiredBlock
        !state.market.isOpen -> CLOSED_BLOCK
        state.market.deposit == LendingDepositGate.ReadFailed -> RETRY_BLOCK
        else -> null
    }

    /** A closed market keeps withdrawals open, a provider that needs a newer app blocks them too */
    private fun withdrawBlock(state: LendingAssetState): EarnBlock? = when {
        state.hasPendingTx -> PENDING_BLOCK
        state.market.deposit.isDepositBlocked -> updateRequiredBlock
        else -> null
    }

    private fun positionOf(state: LendingAssetState): EarnPositionState {
        val position = state.market.position
        return when {
            position != null -> EarnPositionState.Known(
                EarnPosition(
                    cryptoAmount = position.cryptoAmount,
                    earned = null,
                    description = resourceReference(R.string.lending_position_about),
                    rows = listOf(
                        infoRow(
                            label = resourceReference(R.string.token_details_balance_total),
                            value = EarnValue.Amount(position.cryptoAmount),
                            info = resourceReference(
                                R.string.lending_position_total_balance_info,
                                wrappedList(performanceFeeText),
                            ),
                        ),
                        infoRow(
                            label = resourceReference(R.string.token_details_balance_available),
                            value = EarnValue.Amount(state.market.maxWithdraw ?: position.cryptoAmount),
                            info = resourceReference(R.string.lending_position_available_balance_info),
                        ),
                    ),
                    rewards = null,
                    freshness = null,
                ),
            )
            state.market.deposit == LendingDepositGate.ReadFailed -> EarnPositionState.Unknown
            else -> EarnPositionState.None
        }
    }

    internal companion object {
        private val BENEFITS = listOf(
            EarnTextBlock(
                title = resourceReference(R.string.yield_module_promo_screen_cash_out_title),
                description = resourceReference(R.string.yield_module_promo_screen_cash_out_subtitle),
                icon = TangemIconUM.Icon(Icons.ic_lightning_20),
            ),
            EarnTextBlock(
                title = resourceReference(R.string.earn_product_details_lending_withdraw_anytime_title),
                description = resourceReference(R.string.earn_product_details_lending_withdraw_anytime_subtitle),
                icon = TangemIconUM.Icon(Icons.ic_arrow_refresh_20),
            ),
        )
        private val WITHDRAW = Withdraw(
            isGaslessAllowed = true,
            notice = resourceReference(R.string.lending_withdraw_instant_notice),
        )
        val PENDING_BLOCK = EarnBlock(
            reason = resourceReference(R.string.lending_error_previous_transaction_processing),
        )
        val CLOSED_BLOCK = EarnBlock(reason = resourceReference(R.string.lending_error_deposits_paused))
        private val RETRY_BLOCK = EarnBlock(
            reason = resourceReference(R.string.common_unable_to_load),
            action = EarnBlockAction.Retry,
        )

        private fun infoRow(label: TextReference, value: EarnValue, info: TextReference, kind: EarnRowKind? = null) =
            EarnRow(
                label = label,
                value = value,
                info = EarnRowInfo.Text(title = label, text = info),
                kind = kind,
            )
    }
}