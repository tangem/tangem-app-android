package com.tangem.features.earn.impl.info.model

import com.tangem.common.ui.amountScreen.utils.getFiatString
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.formatAsDateTime
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.features.earn.impl.guardedBy
import com.tangem.features.earn.impl.info.EarnInfoActions
import com.tangem.features.earn.impl.info.ui.state.EarnInfoTab
import com.tangem.features.earn.impl.info.ui.state.EarnInfoUM
import com.tangem.features.earn.impl.picker.ui.state.EarnBenefitUM
import com.tangem.features.earn.product.api.product.EarnActionItem
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnHowItWorks
import com.tangem.features.earn.product.api.product.EarnInfoLayout
import com.tangem.features.earn.product.api.product.EarnPosition
import com.tangem.features.earn.product.api.product.EarnPositionState
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnRewards
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnRowKind
import com.tangem.features.earn.product.api.product.EarnTextBlock
import com.tangem.features.earn.product.api.product.toUM
import com.tangem.features.earn.product.api.session.EarnAction
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.Instant
import java.math.BigDecimal
import javax.inject.Inject

internal class EarnInfoConverter @Inject constructor(
    private val actions: EarnInfoActions,
) {

    @Suppress("LongParameterList")
    fun convert(
        product: EarnProduct,
        status: CryptoCurrencyStatus,
        appCurrency: AppCurrency,
        isBalanceHidden: Boolean,
        ready: EarnProductState.Ready,
        callbacks: Callbacks,
    ): EarnInfoUM? {
        val position = (ready.position as? EarnPositionState.Known)?.position ?: return null
        val rate = status.value.fiatRate
        val staleSince = staleSinceOf(ready, position)
        val isStale = staleSince != null

        return EarnInfoUM(
            title = ready.title ?: product.title,
            subtitle = ready.subtitle ?: resourceReference(R.string.lending_position_subtitle),
            balanceFiat = stringReference(
                getFiatString(position.cryptoAmount, rate, appCurrency).orMaskWithStars(isBalanceHidden),
            ),
            balanceCrypto = cryptoText(position.cryptoAmount, status.currency, isBalanceHidden),
            rewards = position.rewards?.let { rewards ->
                rewardsBanner(
                    rewards = rewards,
                    amount = getFiatString(rewards.amount, rate, appCurrency).orMaskWithStars(isBalanceHidden),
                    isStale = isStale,
                    callbacks = callbacks,
                )
            },
            tabs = tabs(ready),
            myFunds = EarnInfoUM.MyFundsUM(
                provider = product.provider.title,
                providerIcon = product.provider.icon,
                description = position.description,
                rows = position.rows.map { row ->
                    row.toUM(callbacks.onInfoClick, callbacks.onLinkClick) { amount ->
                        cryptoText(amount, status.currency, isBalanceHidden)
                    }
                }.toImmutableList(),
                onHowItWorksClick = (ready.howItWorks ?: product.howItWorks)
                    ?.takeIf { it.entries.isNotEmpty() }
                    ?.let { { callbacks.onHowItWorksClick(it) } },
            ),
            benefits = ready.benefits.map { it.toBenefitUM() }.toImmutableList(),
            details = ready.details.map { row -> detailRowUM(row, status.currency, callbacks) }.toImmutableList(),
            secondary = ready.secondary.map { item ->
                button(
                    item = item,
                    variant = TangemButton.Variant.Secondary,
                    size = TangemButton.Size.X12,
                    isStale = isStale,
                    callbacks = callbacks,
                )
            }.toImmutableList(),
            primary = button(
                item = ready.primary,
                variant = TangemButton.Variant.Primary,
                size = TangemButton.Size.X12,
                isStale = isStale,
                callbacks = callbacks,
            ),
            onClose = callbacks.onClose,
            footerNotice = ready.footerNotice,
            strategyDescription = when (ready.infoLayout) {
                EarnInfoLayout.Sections -> null
                EarnInfoLayout.Strategy -> ready.description
            },
            lastUpdate = staleSince?.let(::lastUpdateText),
            earned = position.earnedText(status, appCurrency, isBalanceHidden),
        )
    }

    /** The older of the stale reads, as the screen is only as fresh as its oldest part */
    private fun staleSinceOf(ready: EarnProductState.Ready, position: EarnPosition): Instant? =
        listOfNotNull(ready.freshness, position.freshness).filter { it.isStale }.minOfOrNull { it.asOf }

    private fun EarnPosition.earnedText(
        status: CryptoCurrencyStatus,
        appCurrency: AppCurrency,
        isBalanceHidden: Boolean,
    ): TextReference? {
        val earned = earned?.takeIf { isEarnedShown } ?: return null
        val rate = status.value.fiatRate
        val amount = if (rate != null) {
            getFiatString(earned, rate, appCurrency)
        } else {
            earned.format { crypto(status.currency) }
        }
        return resourceReference(R.string.earn_vault_earned, wrappedList(amount.orMaskWithStars(isBalanceHidden)))
    }

    private fun button(
        item: EarnActionItem,
        variant: TangemButton.Variant,
        size: TangemButton.Size,
        isStale: Boolean,
        callbacks: Callbacks,
    ) = actions.button(
        item = item.guardedBy(isStale = isStale),
        variant = variant,
        size = size,
        onActionClick = callbacks.onActionClick,
        onBlocked = callbacks.onBlocked,
    )

    private fun rewardsBanner(rewards: EarnRewards, amount: String, isStale: Boolean, callbacks: Callbacks) =
        EarnInfoUM.RewardsUM(
            title = resourceReference(R.string.yield_module_rewards_banner_title, wrappedList(amount)),
            description = resourceReference(R.string.yield_module_rewards_banner_subtitle),
            claim = button(
                item = EarnActionItem(rewards.claimAction),
                variant = TangemButton.Variant.Primary,
                size = TangemButton.Size.X9,
                isStale = isStale,
                callbacks = callbacks,
            ),
        )

    private fun tabs(ready: EarnProductState.Ready): ImmutableList<EarnInfoTab> {
        if (ready.infoLayout == EarnInfoLayout.Strategy) return persistentListOf()

        return EarnInfoTab.entries.filter { tab ->
            when (tab) {
                EarnInfoTab.MyFunds -> true
                EarnInfoTab.Benefits -> ready.benefits.isNotEmpty()
                EarnInfoTab.Details -> ready.details.isNotEmpty()
            }
        }.toImmutableList()
    }

    private fun EarnTextBlock.toBenefitUM() = EarnBenefitUM(icon = icon, title = title, description = description)

    /** The one place an amount of the position turns into text, so the header and the rows cannot differ. */
    private fun cryptoText(amount: BigDecimal, currency: CryptoCurrency, isBalanceHidden: Boolean): TextReference =
        stringReference(amount.format { crypto(currency) }.orMaskWithStars(isBalanceHidden))

    private fun detailRowUM(row: EarnRow, currency: CryptoCurrency, callbacks: Callbacks) = row.toUM(
        onInfoClick = { info ->
            callbacks.onDetailRowClick(row.kind)
            callbacks.onInfoClick(info)
        },
        onLinkClick = { url ->
            callbacks.onDetailRowClick(row.kind)
            callbacks.onLinkClick(url)
        },
        amountText = { amount -> cryptoText(amount, currency, isBalanceHidden = false) },
    )

    data class Callbacks(
        val onActionClick: (EarnAction) -> Unit,
        val onBlocked: (EarnBlock) -> Unit,
        val onInfoClick: (EarnRowInfo) -> Unit,
        val onLinkClick: (String) -> Unit,
        val onDetailRowClick: (EarnRowKind?) -> Unit,
        val onHowItWorksClick: (EarnHowItWorks) -> Unit,
        val onClose: () -> Unit,
    )

    private fun lastUpdateText(asOf: Instant): TextReference = resourceReference(
        id = R.string.token_summary_last_update_subtitle,
        formatArgs = wrappedList(asOf.toEpochMilliseconds().formatAsDateTime(DateTimeFormatters.dateTimeMMMdYYYY)),
    )
}