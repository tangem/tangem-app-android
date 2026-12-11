package com.tangem.feature.wallet.presentation.wallet.state.model

import androidx.annotation.DrawableRes
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.notifications.MessageBannerUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.res.generated.icons.*
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.R as CoreUiR

/**
 * Wallet notification types
 */
internal enum class WalletNotificationType {
    Status,
    AddFundsPromo,
    Critical,
    Warning,
    Promo,
    Survey,
    Informational,
}

/**
 * Wallet notification UI model
 *
 * @property messageUM - message to show in notification
 * @property type - type of notification, affects design and priority
 */
internal sealed class WalletNotificationUM(val messageUM: MessageBannerUM, val type: WalletNotificationType) {

    // region Status
    data object SomeNetworksUnreachable : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "SomeNetworksUnreachableNotification",
            title = resourceReference(id = CoreResR.string.warning_some_networks_unreachable_title),
            description = resourceReference(id = CoreResR.string.warning_some_networks_unreachable_message),
            variant = TangemMessageBanner.Variant.Light,
            shouldShowGlowRing = false,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Status,
    )

    data object UsedOutdatedData : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "UsedOutdatedDataNotification",
            title = resourceReference(CoreResR.string.warning_outdated_data_message),
            variant = TangemMessageBanner.Variant.Default,
            shouldShowGlowRing = false,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_cloud_exclamation_20,
                tintReference = { TangemTheme.colors3.icon.secondary },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Status,
    )

    data object FailedCardValidation : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "FailedCardValidationNotification",
            title = resourceReference(id = CoreResR.string.warning_failed_to_verify_card_title),
            description = resourceReference(id = CoreResR.string.warning_failed_to_verify_card_message),
            variant = TangemMessageBanner.Variant.Error,
            shouldShowGlowRing = false,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_error_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.error },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Status,
    )

    data object DevCard : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "DevCardNotification",
            title = resourceReference(id = CoreResR.string.warning_developer_card_title),
            description = resourceReference(id = CoreResR.string.warning_developer_card_message),
            variant = TangemMessageBanner.Variant.Light,
            shouldShowGlowRing = false,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Status,
    )

    data object TestnetCard : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "TestnetCardNotification",
            title = resourceReference(id = CoreResR.string.warning_testnet_card_title),
            description = resourceReference(id = CoreResR.string.warning_testnet_card_message),
            variant = TangemMessageBanner.Variant.Light,
            shouldShowGlowRing = false,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Status,
    )

    data object DemoCard : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "DemoCardNotification",
            title = resourceReference(id = CoreResR.string.warning_demo_mode_title),
            description = resourceReference(id = CoreResR.string.warning_demo_mode_message),
            variant = TangemMessageBanner.Variant.Light,
            shouldShowGlowRing = false,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Status,
    )
    // endregion

    // region Critical
    data class BackupError(val onClick: () -> Unit) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "BackupErrorNotification",
            title = resourceReference(id = CoreResR.string.warning_incomplete_backup_notification_title),
            description = resourceReference(id = CoreResR.string.warning_incomplete_backup_notification_message),
            variant = TangemMessageBanner.Variant.Error,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_error_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.error },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.common_contact_support),
                onClick = onClick,
            ),
        ),
        type = WalletNotificationType.Critical,
    )

    data class MissingBackup(val onClick: () -> Unit) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "MissingBackupNotification",
            title = resourceReference(id = CoreResR.string.warning_no_backup_title),
            description = resourceReference(id = CoreResR.string.warning_no_backup_message),
            variant = TangemMessageBanner.Variant.Error,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.button_start_backup_process),
                onClick = onClick,
            ),
        ),
        type = WalletNotificationType.Critical,
    )

    data class LowSignatures(val count: Int) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "LowSignaturesNotification",
            title = resourceReference(id = CoreResR.string.warning_low_signatures_title),
            description = resourceReference(
                id = CoreResR.string.warning_low_signatures_message,
                formatArgs = wrappedList(count.toString()),
            ),
            variant = TangemMessageBanner.Variant.Warning,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Critical,
    )

    data class FinishWalletActivation(
        val isCritical: Boolean,
        val isBackupExists: Boolean,
        val onClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "FinishWalletActivationNotification",
            title = resourceReference(CoreResR.string.hw_activation_need_title),
            description = if (isBackupExists) {
                resourceReference(CoreResR.string.hw_activation_need_warning_description)
            } else {
                resourceReference(CoreResR.string.hw_activation_need_description)
            },
            variant = TangemMessageBanner.Variant.Warning,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(CoreResR.string.hw_activation_need_finish),
                onClick = onClick,
            ),
        ),
        type = if (isCritical) WalletNotificationType.Critical else WalletNotificationType.Warning,
    )

    data class NumberOfSignedHashesIncorrect(val onCloseClick: () -> Unit) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "NumberOfSignedHashesIncorrectNotification",
            title = resourceReference(id = CoreResR.string.warning_number_of_signed_hashes_incorrect_title),
            description = resourceReference(id = CoreResR.string.warning_number_of_signed_hashes_incorrect_message),
            variant = TangemMessageBanner.Variant.Error,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_error_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.error },
            ),
            iconSize = 20.dp,
            onCloseClick = onCloseClick,
        ),
        type = WalletNotificationType.Critical,
    )
    // endregion

    // region Warning
    data class MissingAddresses(
        @DrawableRes val tangemIcon: Int?,
        val missingAddressesCount: Int,
        val isHotWallet: Boolean,
        val onGenerateClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "MissingAddressesNotification",
            title = resourceReference(id = CoreResR.string.warning_missing_derivation_title),
            description = pluralReference(
                id = if (isHotWallet) {
                    CoreResR.plurals.warning_missing_derivation_no_nfc_message
                } else {
                    CoreResR.plurals.warning_missing_derivation_message
                },
                count = missingAddressesCount,
                formatArgs = wrappedList(missingAddressesCount),
            ),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_info_20,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            iconSize = 20.dp,
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.common_generate_addresses),
                onClick = onGenerateClick,
                iconEnd = tangemIcon?.let {
                    TangemIconUM.Icon(
                        iconRes = tangemIcon,
                        tintReference = { TangemTheme.colors3.icon.inverse.primary },
                    )
                },
            ),
        ),
        type = WalletNotificationType.Warning,
    )

    data class NoAccount(val network: String, val symbol: String, val amount: String) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "NoAccountNotification",
            title = resourceReference(id = CoreResR.string.warning_no_account_title),
            description = resourceReference(
                id = CoreResR.string.no_account_generic,
                wrappedList(network, amount, symbol),
            ),
            variant = TangemMessageBanner.Variant.Light,
            shouldShowGlowRing = false,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_info_20,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Warning,
    )

    data class UnlockWallets(val onClick: () -> Unit) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "UnlockWalletsNotification",
            title = resourceReference(id = CoreResR.string.common_access_denied),
            description = resourceReference(
                id = CoreResR.string.warning_access_denied_message,
                formatArgs = wrappedList(
                    resourceReference(CoreResR.string.common_biometrics),
                ),
            ),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                iconRes = CoreUiR.drawable.ic_lock_24,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            iconSize = 20.dp,
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(CoreResR.string.common_unlock),
                onClick = onClick,
            ),
        ),
        type = WalletNotificationType.Warning,
    )

    data class TangemPayRefreshNeeded(
        private val onRefreshClick: () -> Unit,
        private val buttonText: TextReference,
        private val shouldShowProgress: Boolean,
        private val isColdWallet: Boolean,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "TangemPayRefreshNeeded",
            title = resourceReference(id = CoreResR.string.tangempay_sync_needed_title),
            description = resourceReference(id = CoreResR.string.tangempay_sync_needed_body),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
            primaryButton = TangemMessageBanner.Button(
                text = buttonText,
                onClick = onRefreshClick,
                iconEnd = TangemIconUM.Icon(
                    iconRes = CoreUiR.drawable.ic_tangem_24,
                    tintReference = { TangemTheme.colors3.icon.inverse.primary },
                ).takeIf { isColdWallet },
                isLoading = shouldShowProgress,
            ),
        ),
        type = WalletNotificationType.Warning,
    )

    data class LinkWalletToDevice(
        @DrawableRes private val tangemIcon: Int?,
        private val isHotWallet: Boolean,
        private val shouldShowProgress: Boolean,
        private val onLinkClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "LinkWalletToDeviceNotification",
            title = resourceReference(id = CoreResR.string.warning_link_wallet_title),
            description = resourceReference(
                id = if (isHotWallet) {
                    CoreResR.string.warning_link_wallet_hot_message
                } else {
                    CoreResR.string.warning_link_wallet_cold_message
                },
            ),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(
                    id = if (isHotWallet) CoreResR.string.common_confirm else CoreResR.string.common_scan_card,
                ),
                onClick = onLinkClick,
                iconEnd = tangemIcon?.let {
                    TangemIconUM.Icon(
                        iconRes = tangemIcon,
                        tintReference = { TangemTheme.colors3.icon.inverse.primary },
                    )
                },
                isLoading = shouldShowProgress,
            ),
        ),
        type = WalletNotificationType.Warning,
    )

    data object TangemPayUnreachable : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "TangemPayUnreachable",
            title = resourceReference(id = CoreResR.string.tangempay_temporarily_unavailable),
            description = resourceReference(id = CoreResR.string.tangempay_service_unreachable_try_later),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
        ),
        type = WalletNotificationType.Warning,
    )

    data class SoftUpdateAvailable(val onUpdateClick: () -> Unit) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "SoftUpdateAvailableNotification",
            title = resourceReference(id = CoreResR.string.force_update_banner_title),
            description = resourceReference(id = CoreResR.string.force_update_banner_message),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
            isIconTrailing = true,
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.force_update_action),
                onClick = onUpdateClick,
            ),
        ),
        type = WalletNotificationType.Warning,
    )
    // endregion

    // region Promo
    data class AddFunds(val onClick: () -> Unit) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "AddFundsPromoNotification",
            title = resourceReference(id = CoreResR.string.main_add_funds_promo_title),
            description = resourceReference(id = CoreResR.string.main_add_funds_promo_description),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_arrow_down_20,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.common_add_funds),
                onClick = onClick,
            ),
        ),
        type = WalletNotificationType.AddFundsPromo,
    )

    data class NoteMigration(val onClick: () -> Unit) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "NoteMigrationNotification",
            title = resourceReference(CoreResR.string.wallet_promo_banner_title),
            description = resourceReference(CoreResR.string.wallet_promo_banner_description),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Image(
                imageRes = CoreUiR.drawable.img_banner_note_migration_64,
            ),
            iconSize = 64.dp,
            isIconTrailing = true,
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(CoreResR.string.wallet_promo_banner_button_title),
                onClick = onClick,
            ),
        ),
        type = WalletNotificationType.Promo,
    )

    data class TangemPayPromo(
        private val onLaterClick: () -> Unit,
        private val onLearnMoreClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "TangemPayPromo",
            title = resourceReference(id = CoreResR.string.tangempay_onboarding_banner_title),
            description = resourceReference(id = CoreResR.string.tangempay_get_banner_description),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Image(imageRes = CoreUiR.drawable.ic_visa_in_banner),
            iconSize = 40.dp,
            isIconTrailing = true,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.common_later),
                onClick = onLaterClick,
            ),
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.common_learn_more),
                onClick = onLearnMoreClick,
            ),
        ),
        type = WalletNotificationType.Promo,
    )

    data class UpgradeHotWalletPromo(
        private val onLaterClick: () -> Unit,
        private val onUpgradeClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "UpgradeHotWalletPromo",
            title = resourceReference(id = CoreResR.string.hw_upgrade_to_cold_banner_title),
            description = resourceReference(id = CoreResR.string.hw_upgrade_to_cold_banner_description),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Image(imageRes = CoreUiR.drawable.img_tangem_wallet_72),
            iconSize = 64.dp,
            isIconTrailing = true,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.common_later),
                onClick = onLaterClick,
            ),
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.hw_upgrade),
                onClick = onUpgradeClick,
            ),
        ),
        type = WalletNotificationType.Promo,
    )

    data class YieldBoostPromo(
        val onExploreClick: () -> Unit,
        val onLaterClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "YieldBoostPromoNotification",
            title = combinedReference(
                resourceReference(CoreResR.string.yield_apy_boost_banner_title),
                stringReference(" · "),
                resourceReference(CoreResR.string.yield_apy_boost_banner_title_apy_multiplied),
            ),
            description = resourceReference(CoreResR.string.yield_apy_boost_banner_subtitle),
            // Not present in the Figma reference frame; matched to the other promo banners.
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                iconRes = CoreUiR.drawable.ic_yield_32,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(CoreResR.string.common_later),
                onClick = onLaterClick,
            ),
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(CoreResR.string.yield_apy_boost_banner_button_title),
                onClick = onExploreClick,
            ),
        ),
        type = WalletNotificationType.Promo,
    )

    // endregion

    // region Survey
    data class RateApp(
        val onLikeClick: () -> Unit,
        val onDislikeClick: () -> Unit,
        val onCloseClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "RateAppNotification",
            title = resourceReference(id = CoreResR.string.warning_rate_app_title),
            description = resourceReference(id = CoreResR.string.warning_rate_app_message),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_logo_tangem_20,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.warning_button_could_be_better),
                onClick = onDislikeClick,
            ),
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(id = CoreResR.string.warning_button_like_it),
                onClick = onLikeClick,
            ),
            onCloseClick = onCloseClick,
        ),
        type = WalletNotificationType.Survey,
    )
    // endregion

    // region Informational
    data class PushNotifications(
        val onCloseClick: () -> Unit,
        val onEnabledClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "PushNotificationsNotification",
            title = resourceReference(CoreResR.string.user_push_notification_banner_title),
            description = resourceReference(CoreResR.string.user_push_notification_banner_subtitle),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_bell_20,
                tintReference = { TangemTheme.colors3.icon.primary },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(CoreResR.string.common_later),
                onClick = onCloseClick,
            ),
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(CoreResR.string.common_enable),
                onClick = onEnabledClick,
            ),
        ),
        type = WalletNotificationType.Informational,
    )

    data class CloreMigration(
        val onStartMigrationClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "CloreMigrationNotification",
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
                onClick = onStartMigrationClick,
            ),
        ),
        type = WalletNotificationType.Informational,
    )

    data class AssetsDiscoveryCompleted(
        val onCloseClick: () -> Unit,
        val onManageTokensClick: () -> Unit,
    ) : WalletNotificationUM(
        messageUM = MessageBannerUM(
            id = "AssetsDiscoveryCompletedNotification",
            title = resourceReference(CoreResR.string.initial_wallet_sync_banner_title),
            description = resourceReference(CoreResR.string.initial_wallet_sync_banner_description),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_success_20,
                tintReference = { TangemTheme.colors3.icon.brand },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(CoreResR.string.main_manage_tokens),
                onClick = onManageTokensClick,
            ),
            onCloseClick = onCloseClick,
        ),
        type = WalletNotificationType.Informational,
    )
    // endregion
}