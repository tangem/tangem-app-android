package com.tangem.feature.tokendetails.presentation.tokendetails.state.transformer

import androidx.annotation.DrawableRes
import androidx.compose.ui.unit.dp
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.ui.notifications.MessageBannerUM
import com.tangem.core.ui.R
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.shorted
import com.tangem.core.ui.format.bigdecimal.simple
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.*
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyWarning
import com.tangem.domain.tokens.model.warnings.DynamicAddressesWarnings
import com.tangem.domain.tokens.model.warnings.HederaWarnings
import com.tangem.domain.tokens.model.warnings.KaspaWarnings
import com.tangem.feature.tokendetails.presentation.tokendetails.model.TokenDetailsClickIntents
import com.tangem.feature.tokendetails.presentation.tokendetails.state.TokenDetailsUM
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import com.tangem.core.res.R as CoreResR

@Suppress("LargeClass")
internal class UpdateNotificationsTransformer(
    private val warnings: Set<CryptoCurrencyWarning>,
    private val clickIntents: TokenDetailsClickIntents,
    @DrawableRes private val walletInteractionIcon: Int?,
) : Transformer<TokenDetailsUM> {

    override fun transform(prevState: TokenDetailsUM): TokenDetailsUM {
        val notifications = warnings.map(::mapWarning).toImmutableList()
        return prevState.copy(notifications = notifications)
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private fun mapWarning(warning: CryptoCurrencyWarning): MessageBannerUM {
        return when (warning) {
            is CryptoCurrencyWarning.SomeNetworksUnreachable -> MessageBannerUM(
                id = "networks_unreachable",
                title = resourceReference(CoreResR.string.warning_network_unreachable_title),
                description = resourceReference(CoreResR.string.warning_network_unreachable_message),
                variant = TangemMessageBanner.Variant.Light,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
            )
            is CryptoCurrencyWarning.BalanceNotEnoughForFee -> createFeeWarning(
                FeeWarningParams(
                    id = "balance_not_enough_for_fee",
                    currency = warning.tokenCurrency,
                    networkName = warning.coinCurrency.network.name,
                    feeCurrencyName = warning.coinCurrency.name,
                    feeCurrencySymbol = warning.coinCurrency.symbol,
                    buyCurrency = warning.coinCurrency,
                    iconResId = R.drawable.ic_attention_default_24,
                ),
            )
            is CryptoCurrencyWarning.CustomTokenNotEnoughForFee -> createFeeWarning(
                FeeWarningParams(
                    id = "custom_token_not_enough_for_fee",
                    currency = warning.currency,
                    networkName = warning.feeCurrency?.network?.name ?: warning.networkName,
                    feeCurrencyName = warning.feeCurrencyName,
                    feeCurrencySymbol = warning.feeCurrencySymbol,
                    buyCurrency = warning.feeCurrency,
                    iconResId = R.drawable.ic_attention_default_24,
                ),
            )
            is CryptoCurrencyWarning.BeaconChainShutdown -> MessageBannerUM(
                id = "beacon_chain_shutdown",
                title = resourceReference(CoreResR.string.warning_beacon_chain_retirement_title),
                description = resourceReference(CoreResR.string.warning_beacon_chain_retirement_content),
                variant = TangemMessageBanner.Variant.Light,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
            )
            is HederaWarnings.AssociateWarning -> MessageBannerUM(
                id = "hedera_associate",
                title = resourceReference(CoreResR.string.warning_hedera_missing_token_association_title),
                description = resourceReference(CoreResR.string.warning_hedera_missing_token_association_message_brief),
                variant = TangemMessageBanner.Variant.Light,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
                secondaryButton = TangemMessageBanner.Button(
                    text = resourceReference(CoreResR.string.warning_hedera_missing_token_association_button_title),
                    onClick = clickIntents::onAssociateClick,
                ),
            )
            is HederaWarnings.AssociateWarningWithFee -> MessageBannerUM(
                id = "hedera_associate_fee",
                title = resourceReference(CoreResR.string.warning_hedera_missing_token_association_title),
                description = resourceReference(
                    CoreResR.string.warning_hedera_missing_token_association_message,
                    wrappedList(
                        warning.fee.format { crypto(symbol = "", decimals = warning.feeCurrencyDecimals) },
                        warning.feeCurrencySymbol,
                    ),
                ),
                variant = TangemMessageBanner.Variant.Light,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
                secondaryButton = TangemMessageBanner.Button(
                    text = resourceReference(CoreResR.string.warning_hedera_missing_token_association_button_title),
                    onClick = clickIntents::onAssociateClick,
                ),
            )
            is CryptoCurrencyWarning.RequiredTrustline -> MessageBannerUM(
                id = "required_trustline",
                title = resourceReference(CoreResR.string.warning_token_trustline_title),
                description = resourceReference(
                    CoreResR.string.warning_token_trustline_subtitle,
                    wrappedList(
                        warning.requiredAmount.format { crypto(symbol = "", warning.currencyDecimals) }.trim(),
                        warning.currencySymbol,
                    ),
                ),
                variant = TangemMessageBanner.Variant.Light,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
                secondaryButton = TangemMessageBanner.Button(
                    text = resourceReference(CoreResR.string.warning_token_trustline_button_title),
                    onClick = clickIntents::onOpenTrustlineClick,
                ),
            )
            is KaspaWarnings.IncompleteTransaction -> MessageBannerUM(
                id = "kaspa_incomplete",
                title = resourceReference(CoreResR.string.warning_kaspa_unfinished_token_transaction_title),
                description = resourceReference(
                    CoreResR.string.warning_kaspa_unfinished_token_transaction_message,
                    wrappedList(
                        warning.amount.format { crypto(symbol = "", decimals = warning.currencyDecimals) },
                        warning.currencySymbol,
                    ),
                ),
                variant = TangemMessageBanner.Variant.Light,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
                secondaryButton = TangemMessageBanner.Button(
                    text = resourceReference(CoreResR.string.common_cancel),
                    onClick = clickIntents::onDismissIncompleteTransactionClick,
                ),
                primaryButton = TangemMessageBanner.Button(
                    text = resourceReference(CoreResR.string.alert_button_try_again),
                    onClick = clickIntents::onRetryIncompleteTransactionClick,
                    iconEnd = walletInteractionIcon?.let { iconRes ->
                        TangemIconUM.Icon(
                            iconRes = iconRes,
                            tintReference = { TangemTheme.colors3.icon.inverse.primary },
                        )
                    },
                ),
            )
            is CryptoCurrencyWarning.MigrationMaticToPol -> MessageBannerUM(
                id = "migration_matic_pol",
                title = resourceReference(CoreResR.string.warning_matic_migration_title),
                description = resourceReference(CoreResR.string.warning_matic_migration_message),
                variant = TangemMessageBanner.Variant.Light,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
            )
            is CryptoCurrencyWarning.MigrationClore -> MessageBannerUM(
                id = "migration_clore",
                title = resourceReference(CoreResR.string.warning_clore_migration_title),
                description = resourceReference(CoreResR.string.warning_clore_migration_description),
                variant = TangemMessageBanner.Variant.Light,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
                secondaryButton = TangemMessageBanner.Button(
                    text = resourceReference(CoreResR.string.warning_clore_migration_button),
                    onClick = clickIntents::onCloreMigrationClick,
                ),
            )
            is DynamicAddressesWarnings.FundsFound -> MessageBannerUM(
                id = "dynamic_addresses_funds_found",
                title = resourceReference(CoreResR.string.dynamic_addresses_notification_funds_found_title),
                description = resourceReference(CoreResR.string.dynamic_addresses_notification_funds_found_description),
                variant = TangemMessageBanner.Variant.Light,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
                secondaryButton = TangemMessageBanner.Button(
                    text = resourceReference(CoreResR.string.common_learn_more),
                    onClick = clickIntents::onDynamicAddressesFundsFoundLearnMoreClick,
                ),
            )
            is CryptoCurrencyWarning.ExistentialDeposit -> MessageBannerUM(
                id = "existential_deposit",
                title = resourceReference(CoreResR.string.warning_existential_deposit_title),
                description = resourceReference(
                    CoreResR.string.warning_existential_deposit_message,
                    wrappedList(warning.currencyName, warning.edStringValueWithSymbol),
                ),
                variant = TangemMessageBanner.Variant.Light,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_info_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
                iconSize = 20.dp,
            )
            is CryptoCurrencyWarning.Rent -> MessageBannerUM(
                id = "rent_info",
                title = resourceReference(CoreResR.string.warning_rent_fee_title),
                description = resourceReference(
                    CoreResR.string.warning_solana_rent_fee_message,
                    wrappedList(
                        warning.rent,
                        warning.exemptionAmount.format { crypto(warning.cryptoCurrency) },
                    ),
                ),
                variant = TangemMessageBanner.Variant.Light,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_info_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
                iconSize = 20.dp,
                secondaryButton = TangemMessageBanner.Button(
                    text = resourceReference(CoreResR.string.common_later),
                    onClick = clickIntents::onCloseRentInfoNotification,
                ),
            )
            is CryptoCurrencyWarning.SomeNetworksNoAccount -> MessageBannerUM(
                id = "networks_no_account",
                title = resourceReference(CoreResR.string.warning_no_account_title),
                description = resourceReference(
                    CoreResR.string.no_account_generic,
                    wrappedList(
                        warning.amountCurrency.network.name,
                        warning.amountToCreateAccount.format {
                            crypto(symbol = "", decimals = warning.amountCurrency.decimals)
                        }.trim(),
                        warning.amountCurrency.network.currencySymbol,
                    ),
                ),
                variant = TangemMessageBanner.Variant.Light,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_info_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
                iconSize = 20.dp,
            )
            is CryptoCurrencyWarning.TopUpWithoutReserve -> MessageBannerUM(
                id = "top_up_without_reserve",
                title = resourceReference(CoreResR.string.warning_no_account_title),
                description = resourceReference(CoreResR.string.no_account_send_to_create),
                variant = TangemMessageBanner.Variant.Light,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_info_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
                iconSize = 20.dp,
            )
            is CryptoCurrencyWarning.FeeResourceInfo -> MessageBannerUM(
                id = "fee_resource_info",
                title = resourceReference(CoreResR.string.koinos_mana_level_title),
                description = resourceReference(
                    CoreResR.string.koinos_mana_level_description,
                    wrappedList(
                        formatMana(warning.amount),
                        warning.maxAmount?.let(::formatMana) ?: run {
                            TangemLogger.e(
                                "FeeResource maxAmount cannot be null in Koinos. Check KoinosWalletManager",
                            )
                            ""
                        },
                    ),
                ),
                variant = TangemMessageBanner.Variant.Light,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_info_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
                iconSize = 20.dp,
            )
            is CryptoCurrencyWarning.UsedOutdatedDataWarning -> MessageBannerUM(
                id = "used_outdated_data",
                title = resourceReference(CoreResR.string.warning_outdated_data_title),
                description = resourceReference(CoreResR.string.warning_outdated_data_message),
                variant = TangemMessageBanner.Variant.Default,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_cloud_exclamation_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
                iconSize = 20.dp,
            )
            is CryptoCurrencyWarning.IncompleteBalance -> MessageBannerUM(
                id = "incomplete_balance",
                title = resourceReference(CoreResR.string.warning_incomplete_balance_title),
                description = resourceReference(
                    CoreResR.string.warning_incomplete_balance_message,
                    wrappedList(
                        warning.unspentsLimit.toBigDecimal().format { simple(decimals = 0) },
                        warning.networkName,
                        warning.currencySymbol,
                    ),
                ),
                variant = TangemMessageBanner.Variant.Default,
                shouldShowGlowRing = false,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_warning_20_filled,
                    tintReference = { TangemTheme.colors3.icon.status.warning },
                ),
                iconSize = 20.dp,
            )
        }
    }

    private fun createFeeWarning(params: FeeWarningParams): MessageBannerUM {
        val buyButton = params.buyCurrency?.let { buyCurrency ->
            TangemMessageBanner.Button(
                text = resourceReference(
                    CoreResR.string.common_buy_currency,
                    wrappedList(params.feeCurrencySymbol),
                ),
                onClick = { clickIntents.onBuyCoinClick(buyCurrency) },
            )
        }

        return MessageBannerUM(
            id = params.id,
            title = resourceReference(
                CoreResR.string.warning_send_blocked_funds_for_fee_title,
                wrappedList(params.feeCurrencyName),
            ),
            description = resourceReference(
                CoreResR.string.warning_send_blocked_funds_for_fee_message,
                wrappedList(
                    params.currency.name,
                    params.networkName,
                    params.currency.name,
                    params.feeCurrencyName,
                    params.feeCurrencySymbol,
                ),
            ),
            variant = TangemMessageBanner.Variant.Light,
            shouldShowGlowRing = buyButton != null,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
            secondaryButton = buyButton,
        )
    }

    private fun formatMana(amount: BigDecimal): String {
        return amount.format { crypto(symbol = "", decimals = Blockchain.Koinos.decimals()).shorted() }
    }
}

private data class FeeWarningParams(
    val id: String,
    val currency: CryptoCurrency,
    val networkName: String,
    val feeCurrencyName: String,
    val feeCurrencySymbol: String,
    val buyCurrency: CryptoCurrency?,
    val iconResId: Int,
)