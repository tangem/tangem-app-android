package com.tangem.features.walletconnect.connections.utils

import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.message.*
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM.Icon.Type
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.walletconnect.transaction.routes.WcTransactionRoutes
import com.tangem.core.ui.R as CoreUiR

internal object WcAlertsFactory {

    fun createCommonTransactionAppInfoAlertUM(alertType: WcTransactionRoutes.Alert.Type) = when (alertType) {
        is WcTransactionRoutes.Alert.Type.Verified ->
            createVerifiedDomainAlert(alertType.appName)
        is WcTransactionRoutes.Alert.Type.UnknownDomain ->
            createUnknownDomainAlert()
        is WcTransactionRoutes.Alert.Type.UnsafeDomain ->
            createUnsafeDomainAlert()
        is WcTransactionRoutes.Alert.Type.BlockAidErrorInfo ->
            createMaliciousDAppAlert(
                description = alertType.description,
                activeButtonOnClick = alertType.onClick,
                iconType = alertType.iconType,
                iconBgType = alertType.iconBgType,
            )
        is WcTransactionRoutes.Alert.Type.UnknownError ->
            createUnknownErrorAlert(alertType.errorMessage, alertType.onDismiss, alertType.onRetry)
    }

    fun createUnknownDomainAlert(activeButtonOnClick: (() -> Unit)? = null): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.img_knight_shield_32) {
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                }
                title = resourceReference(R.string.security_alert_title)
                body = resourceReference(R.string.wc_alert_domain_issues_description)
                chip(resourceReference(R.string.wc_alert_audit_unknown_domain)) {
                    type = MessageBottomSheetUM.Chip.Type.Unspecified
                }
            }
            primaryButton {
                text = resourceReference(R.string.common_cancel)
                onClick { closeBs() }
            }
            if (activeButtonOnClick != null) {
                secondaryButton {
                    text = resourceReference(R.string.wc_alert_connect_anyway)
                    onClick { activeButtonOnClick() }
                }
            }
        }
    }

    fun createInvalidDomainAlert(onDismiss: () -> Unit): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.ic_wallet_connect_24) {
                    type = Type.Informative
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                }
                title = resourceReference(R.string.wc_errors_invalid_domain_title)
                body = resourceReference(R.string.wc_errors_invalid_domain_subtitle)
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { onDismiss() }
            }
            onDismissRequest = onDismiss
        }
    }

    fun createUnsafeDomainAlert(activeButtonOnClick: (() -> Unit)? = null): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.img_knight_shield_32) {
                    type = Type.Warning
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Warning
                }
                title = resourceReference(R.string.security_alert_title)
                body = resourceReference(R.string.wc_alert_domain_issues_description)
                chip(resourceReference(R.string.wc_alert_audit_malicious_domain)) {
                    type = MessageBottomSheetUM.Chip.Type.Warning
                }
            }
            primaryButton {
                text = resourceReference(R.string.common_cancel)
                onClick { closeBs() }
            }
            if (activeButtonOnClick != null) {
                secondaryButton {
                    text = resourceReference(R.string.wc_alert_connect_anyway)
                    onClick { activeButtonOnClick() }
                }
            }
        }
    }

    fun createUnsupportedDomainAlert(appName: String, onDismiss: () -> Unit): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.ic_wallet_connect_24) {
                    type = Type.Informative
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                }
                title = resourceReference(R.string.wc_alert_unsupported_dapps_title)
                body = resourceReference(R.string.wc_alert_unsupported_dapps_description, wrappedList(appName))
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { onDismiss() }
            }
            onDismissRequest = onDismiss
        }
    }

    fun createUriAlreadyUsedAlert(onDismiss: () -> Unit): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.ic_wallet_connect_24) {
                    type = Type.Informative
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                }
                title = resourceReference(R.string.wc_uri_already_used_title)
                body = resourceReference(R.string.wc_uri_already_used_description)
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { onDismiss() }
            }
            onDismissRequest = onDismiss
        }
    }

    fun createUriExpiredAlert(onDismiss: () -> Unit): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.ic_wallet_connect_24) {
                    type = Type.Informative
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                }
                title = resourceReference(R.string.wc_errors_proposal_expired_title)
                body = resourceReference(R.string.wc_errors_proposal_expired_subtitle)
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { onDismiss() }
            }
            onDismissRequest = onDismiss
        }
    }

    fun createTimeoutExceptionAlert(onDismiss: () -> Unit): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.ic_wallet_connect_24) {
                    type = Type.Informative
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                }
                title = resourceReference(R.string.wc_alert_request_timeout_title)
                body = resourceReference(R.string.wc_alert_request_timeout_description)
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { onDismiss() }
            }
        }
    }

    fun createUnsupportedChainAlert(appName: String, onDismiss: () -> Unit): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.ic_network_new_24) {
                    type = Type.Informative
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.SameAsTint
                }
                title = resourceReference(R.string.wc_alert_unsupported_networks_title)
                body = resourceReference(R.string.wc_alert_unsupported_networks_description, wrappedList(appName))
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { onDismiss() }
            }
            onDismissRequest = onDismiss
        }
    }

    private fun createUnknownErrorAlert(
        errorMessage: String?,
        onDismiss: () -> Unit,
        onRetry: () -> Unit,
    ): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.img_attention_20) {
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                }
                title = resourceReference(R.string.wc_alert_unknown_error_title)
                body = if (errorMessage.isNullOrEmpty()) {
                    resourceReference(R.string.wc_alert_unknown_error_description_no_error_code)
                } else {
                    resourceReference(
                        R.string.wc_alert_unknown_error_description,
                        wrappedList(errorMessage),
                    )
                }
            }
            primaryButton {
                text = resourceReference(R.string.alert_button_try_again)
                onClick { onRetry() }
            }
            secondaryButton {
                text = resourceReference(R.string.common_cancel)
                onClick { onDismiss() }
            }
            onDismissRequest = onDismiss
        }
    }

    private fun createMaliciousDAppAlert(
        description: String?,
        activeButtonOnClick: (() -> Unit),
        iconType: Type,
        iconBgType: MessageBottomSheetUM.Icon.BackgroundType,
    ): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.img_knight_shield_32) {
                    type = iconType
                    backgroundType = iconBgType
                }
                title = resourceReference(R.string.security_alert_title)
                if (!description.isNullOrEmpty()) {
                    body = TextReference.Str(description)
                }
            }
            primaryButton {
                text = resourceReference(R.string.common_cancel)
                onClick { closeBs() }
            }
            secondaryButton {
                text = resourceReference(R.string.wc_alert_sign_anyway)
                onClick { activeButtonOnClick() }
            }
        }
    }

    fun createVerifiedDomainAlert(appName: String): MessageBottomSheetUM {
        return messageBottomSheetUM {
            infoBlock {
                icon(CoreUiR.drawable.img_approvale2_20) {
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Accent
                }
                title = resourceReference(R.string.wc_alert_verified_domain_title)
                body = resourceReference(R.string.wc_alert_verified_domain_description, wrappedList(appName))
            }
            secondaryButton {
                text = resourceReference(R.string.common_done)
                onClick { closeBs() }
            }
        }
    }
}