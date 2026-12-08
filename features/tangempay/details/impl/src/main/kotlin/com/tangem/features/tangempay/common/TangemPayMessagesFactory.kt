package com.tangem.features.tangempay.common

import com.tangem.core.ui.R
import com.tangem.core.ui.components.bottomsheets.message.*
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.BottomSheetMessage
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.bottomSheetMessage
import com.tangem.core.ui.message.modalMessage
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_error_28
import com.tangem.core.ui.res.generated.icons.ic_snowflake_20
import com.tangem.core.ui.res.generated.icons.ic_sun_20

internal object TangemPayMessagesFactory {

    fun createErrorMessage(errorType: TangemPayDetailsErrorType): BottomSheetMessage {
        return when (errorType) {
            TangemPayDetailsErrorType.Receive -> bottomSheetMessage {
                infoBlock {
                    icon(R.drawable.img_attention_20) {
                        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                    }
                    title = TextReference.Res(R.string.tangempay_card_details_receive_error_title)
                    body = TextReference.Res(R.string.tangempay_card_details_receive_error_description)
                }
                primaryButton {
                    text = resourceReference(R.string.common_got_it)
                    onClick { closeBs() }
                }
            }
            TangemPayDetailsErrorType.Withdraw -> bottomSheetMessage {
                infoBlock {
                    icon(R.drawable.img_attention_20) {
                        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                    }
                    title = TextReference.Res(R.string.tangempay_card_details_withdraw_error_title)
                    body = TextReference.Res(R.string.tangempay_card_details_receive_error_description)
                }
                primaryButton {
                    text = resourceReference(R.string.common_got_it)
                    onClick { closeBs() }
                }
            }
            TangemPayDetailsErrorType.WithdrawInProgress -> createWithdrawalInProgressMessage(onDismissed = {})
            TangemPayDetailsErrorType.ServiceUnavailable -> bottomSheetMessage {
                infoBlock {
                    icon(R.drawable.img_attention_20) {
                        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                    }
                    title = TextReference.Res(R.string.tangempay_service_unavailable_title)
                    body = TextReference.Res(R.string.tangempay_card_details_receive_error_description)
                }
                primaryButton {
                    text = resourceReference(R.string.common_got_it)
                    onClick { closeBs() }
                }
            }
            TangemPayDetailsErrorType.NothingToWithdraw -> bottomSheetMessage {
                infoBlock {
                    icon(R.drawable.img_attention_20) {
                        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                    }
                    title = TextReference.Res(R.string.common_insufficient_balance)
                    body = TextReference.Res(R.string.token_button_unavailability_reason_empty_balance_send)
                }
                primaryButton {
                    text = resourceReference(R.string.common_got_it)
                    onClick { closeBs() }
                }
            }
        }
    }

    fun createWithdrawalInProgressMessage(onDismissed: () -> Unit): BottomSheetMessage = bottomSheetMessage {
        withdrawInProgressInfoBlock()
        secondaryButton {
            text = resourceReference(R.string.common_got_it)
            onClick { closeBs() }
        }
        onDismiss(onDismissed)
    }

    fun createActiveWithdrawalMessage(onCancelTransferClick: () -> Unit): BottomSheetMessage {
        return bottomSheetMessage {
            withdrawInProgressInfoBlock()
            secondaryButton {
                text = resourceReference(R.string.tangempay_withdraw_bank_cancel_transfer)
                onClick {
                    onCancelTransferClick()
                    closeBs()
                }
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { closeBs() }
            }
        }
    }

    fun createRejectedWithdrawalMessage(onDismissed: () -> Unit): ModalMessage = modalMessage {
        status {
            variant = TangemModalStatus.Variant.Warning
            title = resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_title)
            description = resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_description)
        }
        primaryButton { text = resourceReference(R.string.common_got_it) }
        onDismiss(onDismissed)
    }

    fun createFreezeCardMessage(onFreezeClicked: () -> Unit): BottomSheetMessage {
        return bottomSheetMessage {
            infoBlock {
                vector(Icons.ic_snowflake_20) {
                    type = MessageBottomSheetUM.Vector.Type.Informative
                    backgroundType = MessageBottomSheetUM.Vector.BackgroundType.Informative
                }
                title = TextReference.Res(R.string.tangem_pay_freeze_card_alert_title)
                body = TextReference.Res(R.string.tangem_pay_freeze_card_alert_body)
            }
            secondaryButton {
                text = resourceReference(R.string.common_cancel)
                onClick {
                    closeBs()
                }
            }
            primaryButton {
                text = resourceReference(R.string.tangem_pay_freeze_card_freeze)
                onClick {
                    onFreezeClicked()
                    closeBs()
                }
            }
        }
    }

    fun createUnfreezeCardMessage(onUnfreezeClicked: () -> Unit): BottomSheetMessage {
        return bottomSheetMessage {
            infoBlock {
                vector(Icons.ic_sun_20) {
                    type = MessageBottomSheetUM.Vector.Type.Attention
                    backgroundType = MessageBottomSheetUM.Vector.BackgroundType.Attention
                }
                title = TextReference.Res(R.string.tangem_pay_unfreeze_card_alert_title)
                body = TextReference.Res(R.string.tangem_pay_unfreeze_card_alert_body)
            }
            secondaryButton {
                text = resourceReference(R.string.common_cancel)
                onClick {
                    closeBs()
                }
            }
            primaryButton {
                text = resourceReference(R.string.tangempay_card_details_unfreeze_card)
                onClick {
                    onUnfreezeClicked()
                    closeBs()
                }
            }
        }
    }

    fun createProtectionNotSetMessage(onOpenSettingsClick: () -> Unit): BottomSheetMessage {
        return bottomSheetMessage {
            infoBlock {
                icon(R.drawable.ic_lock_24) {
                    type = MessageBottomSheetUM.Icon.Type.Attention
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                }
                title = resourceReference(R.string.tangempay_card_details_protection_not_set_title)
                body = resourceReference(R.string.tangempay_card_details_protection_not_set_description)
            }
            secondaryButton {
                text = resourceReference(R.string.tangempay_card_details_protection_not_set_button)
                onClick {
                    onOpenSettingsClick()
                    closeBs()
                }
            }
        }
    }

    fun createStayOnPlanMessage(
        planName: String,
        targetPlanName: String,
        onStayClick: () -> Unit,
    ): BottomSheetMessage {
        return bottomSheetMessage {
            infoBlock {
                icon(R.drawable.ic_heart_20) {
                    type = MessageBottomSheetUM.Icon.Type.Informative
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Informative
                }
                title = resourceReference(R.string.tangempay_current_plan_stay_sheet_title, wrappedList(planName))
                body = resourceReference(
                    R.string.tangempay_current_plan_stay_sheet_body,
                    wrappedList(targetPlanName),
                )
            }
            secondaryButton {
                text = resourceReference(R.string.common_cancel)
                onClick { closeBs() }
            }
            primaryButton {
                text = resourceReference(R.string.tangempay_current_plan_stay_button, wrappedList(planName))
                onClick {
                    onStayClick()
                    closeBs()
                }
            }
        }
    }

    fun createGenericError(): DialogMessage {
        return DialogMessage(
            title = resourceReference(R.string.common_something_went_wrong),
            message = resourceReference(R.string.common_try_again_later),
        )
    }

    fun createAddToGoogleWalletError(): DialogMessage {
        return DialogMessage(
            title = resourceReference(R.string.tangempay_card_details_add_to_wallet_error_title),
            message = resourceReference(R.string.tangempay_card_details_add_to_wallet_error_description),
        )
    }

    fun createAddToGoogleWalletNetworkError(): DialogMessage {
        return DialogMessage(
            title = resourceReference(R.string.tangempay_card_details_add_to_wallet_error_title),
            message = resourceReference(R.string.hw_cloud_backup_error_network),
        )
    }

    fun createAddToGoogleWalletRateLimitError(): DialogMessage {
        return DialogMessage(
            title = resourceReference(R.string.tangempay_card_details_add_to_wallet_error_title),
            message = resourceReference(R.string.tangempay_card_details_add_to_wallet_error_rate_limit),
        )
    }

    fun createAddToGoogleWalletUnavailableError(): DialogMessage {
        return DialogMessage(
            title = resourceReference(R.string.tangempay_card_details_add_to_wallet_error_title),
            message = resourceReference(R.string.tangempay_card_details_add_to_wallet_error_wallet_unavailable),
        )
    }

    fun createOrderFailedMessage(onRetryClick: (() -> Unit)?): BottomSheetMessage {
        return bottomSheetMessage {
            errorInfoBlock {
                title = resourceReference(R.string.common_something_went_wrong)
                body = resourceReference(R.string.common_try_again_later)
            }
            closeOrRetryButtons(onRetryClick = onRetryClick)
        }
    }

    fun createSubmitRejectedMessage(
        title: TextReference,
        onCloseClick: () -> Unit = {},
        onRetryClick: (() -> Unit)? = null,
    ): BottomSheetMessage {
        return bottomSheetMessage {
            errorInfoBlock { this.title = title }
            closeOrRetryButtons(onCloseClick = onCloseClick, onRetryClick = onRetryClick)
        }
    }

    fun createFutureFeature(onGotItClick: () -> Unit): BottomSheetMessage {
        return bottomSheetMessage {
            infoBlock {
                icon(R.drawable.ic_credit_card_add_24) {
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Accent
                }
                title = resourceReference(R.string.tangempay_feature_will_be_available_soon)
                body = resourceReference(R.string.tangempay_feature_will_be_available_soon_description)
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick {
                    onGotItClick()
                    closeBs()
                }
            }
        }
    }

    fun createMaximumCardsIssuedMessage(): BottomSheetMessage {
        return bottomSheetMessage {
            infoBlock {
                icon(R.drawable.ic_warning_20) {
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                }
                title = resourceReference(R.string.tangempay_maximum_cards_issued_title)
                body = resourceReference(R.string.tangempay_maximum_cards_issued_description)
            }
            primaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { closeBs() }
            }
        }
    }

    fun createMaximumCardsForPlanIssuedMessage(onUpgradeClick: (() -> Unit)?): BottomSheetMessage {
        return bottomSheetMessage {
            infoBlock {
                icon(R.drawable.ic_warning_20) {
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                }
                title = resourceReference(R.string.tangempay_maximum_cards_issued_for_plan_title)
                body = resourceReference(R.string.tangempay_maximum_cards_issued_for_plan_description)
            }
            if (onUpgradeClick != null) {
                secondaryButton {
                    text = resourceReference(R.string.common_cancel)
                    onClick { closeBs() }
                }
                primaryButton {
                    text = resourceReference(R.string.tangempay_maximum_cards_issued_for_plan_upgrade_btn)
                    onClick {
                        onUpgradeClick()
                        closeBs()
                    }
                }
            } else {
                primaryButton {
                    text = resourceReference(R.string.common_got_it)
                    onClick { closeBs() }
                }
            }
        }
    }
}

private fun MessageBottomSheetUM.withdrawInProgressInfoBlock() = infoBlock {
    icon(R.drawable.ic_clock_24) {
        type = MessageBottomSheetUM.Icon.Type.Informative
        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Informative
    }
    title = TextReference.Res(R.string.tangempay_card_details_withdraw_in_progress_title)
    body = TextReference.Res(R.string.tangempay_card_details_withdraw_in_progress_description)
}

private fun MessageBottomSheetUM.errorInfoBlock(init: MessageBottomSheetUM.InfoBlock.() -> Unit) = infoBlock {
    vector(Icons.ic_error_28) {
        type = MessageBottomSheetUM.Vector.Type.Attention
        backgroundType = MessageBottomSheetUM.Vector.BackgroundType.Attention
    }
    init()
}

private fun MessageBottomSheetUM.closeOrRetryButtons(onCloseClick: () -> Unit = {}, onRetryClick: (() -> Unit)?) {
    if (onRetryClick != null) {
        secondaryButton {
            text = resourceReference(R.string.common_close)
            onClick {
                onCloseClick()
                closeBs()
            }
        }
        primaryButton {
            text = resourceReference(R.string.common_retry)
            onClick {
                onRetryClick()
                closeBs()
            }
        }
    } else {
        primaryButton {
            text = resourceReference(R.string.common_close)
            onClick {
                onCloseClick()
                closeBs()
            }
        }
    }
}